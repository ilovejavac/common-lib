# TypeScript ID Worker 使用手册

这份实现把 `common-core` 中的 Snowflake ID、`IDWorker` 和 `IntEncoder` 合并成一个无外部依赖的 TypeScript 文件。

文件位置为 `common-core/typescript/id-worker.ts`。

## 特性

- Snowflake ID 使用 64 位有符号整数表示，API 返回 `bigint`。
- 时间戳起点为 `2018-11-17`，与 Java 版本一致。
- `workerId` 占 4 位，取值范围为 `0–15`。
- 随机位占 4 位，序列号占 12 位。
- 同一毫秒最多生成 `4096` 个 ID。
- 发生时钟回拨时，随机位递增并等待系统时间恢复。
- 支持通过 `WORKER_ID` 环境变量配置，无外部运行时依赖。
- `idWorker` 和 `idWorker.intEncoder` 是冻结的单例对象。

## 接入方式

### 直接复制文件

将 `id-worker.ts` 复制到目标项目的源码目录，然后直接导入。

```ts
import { idWorker } from "./id-worker";
```

该文件只有 TypeScript 和 JavaScript 内置能力，不需要安装 npm 依赖。

### 作为内部共享源码

如果多个项目位于同一个仓库，可以通过源码路径或 workspace 包导入。目标项目需要使用支持 `bigint` 的 TypeScript 编译目标。

```json
{
  "compilerOptions": {
    "target": "ES2020",
    "module": "NodeNext",
    "moduleResolution": "NodeNext",
    "strict": true
  }
}
```

如果项目编译成 CommonJS，使用项目现有的 TypeScript 模块配置即可，确保 `target` 至少为 `ES2020`。

## 配置 workerId

在 Node.js 或 Bun 中，在启动应用前设置 `WORKER_ID`。

```bash
WORKER_ID=3 bun app.ts
```

未设置时默认使用 `0`。首次导入时读取配置，空值、非十进制整数或超出 `0–15` 的值会抛出 `RangeError`。修改环境变量后需重启应用。

每个同时发号的进程、容器或 Worker 线程应使用不同的值，范围是 `0–15`。例如多个服务可以分配如下值。

```text
order-service   0
payment-service 1
message-worker  2
```

不要让两个同时运行的发号实例使用相同的 `workerId`，否则它们可能产生重复 ID。

## 生成 ID

### 生成数字 ID

```ts
const id: bigint = idWorker.nextID();

console.log(id.toString());
```

`bigint` 不能直接和 `number` 混合计算，也不能直接交给 `JSON.stringify`。

```ts
const payload = {
  id: idWorker.nextID().toString(),
};

JSON.stringify(payload);
```

数据库驱动或 ORM 如果只接受 JavaScript `number`，不要强制转换。`number` 无法精确表示所有 64 位 ID，优先以字符串或数据库的 64 位整数类型保存。

### 生成短字符串 ID

```ts
const shortId: string = idWorker.newId();
```

`newId()` 是把 Snowflake 数字 ID 编码成 Base36 字符串。它是短 ID，不能单独完成短链接跳转。

短链接需要保存短码和原始 URL 的映射。

```ts
const code = idWorker.newId();

await db.shortLinks.insert({
  code,
  targetUrl: "https://example.com/article/123",
});
```

访问 `/s/:code` 时，根据 `code` 查询 `targetUrl`，再返回 HTTP 重定向。

## 使用 IntEncoder

`IntEncoder` 通过 `idWorker.intEncoder` 暴露，和 Java 版字符表一致。

```ts
const { intEncoder } = idWorker;

const base36 = intEncoder.encode36(123456789n);
const base52 = intEncoder.encode52(123456789n);
const base62 = intEncoder.encode62(123456789n);

console.log(intEncoder.decode36(base36));
console.log(intEncoder.decode52(base52));
console.log(intEncoder.decode62(base62));
```

支持最小长度补位。

```ts
intEncoder.encode36(36n, 5); // "00010"
intEncoder.encode52(0n, 4);  // "aaaa"
intEncoder.encode62(62n, 5); // "00010"
```

编码方法和字符表如下。

| 方法 | 字符表 |
| --- | --- |
| `encode36` / `decode36` | `0-9a-z` |
| `encode52` / `decode52` | `a-zA-Z` |
| `encode62` / `decode62` | `0-9a-zA-Z` |

## 单例行为

文件只导出 `idWorker`。

```ts
import { idWorker } from "./id-worker";
```

同一个 JavaScript 运行环境中重复导入，得到的是同一个对象，发号序列和时钟状态不会被重置。

```ts
const first = await import("./id-worker");
const second = await import("./id-worker");

console.log(first.idWorker === second.idWorker); // true
```

如果启动了多个独立进程，每个进程都有自己的内存状态。此时必须通过不同的 `WORKER_ID` 区分发号实例。

## 浏览器和 Worker 线程

该实现可以在支持 `BigInt` 的现代浏览器、Node.js、Bun 和 Web Worker 中使用。浏览器和 Web Worker 通常没有进程环境变量，会使用源码顶部的 `DEFAULT_WORKER_ID`。如果多个 Worker 同时发号，为各自的入口提供不同的 workerId 配置。

## 测试和验证

在项目根目录执行类型检查。

```bash
tsc --noEmit --strict --target ES2020 common-core/typescript/id-worker.ts
```

可以用下面的代码快速检查生成和编解码。

```ts
import { idWorker } from "./id-worker";

const id = idWorker.nextID();
const code = idWorker.newId();
const restored = idWorker.intEncoder.decode36(code);

console.log({ id: id.toString(), code, restored: restored.toString() });
```

`newId()` 生成的字符串只适用于由同一套 Base36 编码规则解码的 ID。业务系统仍需要自行保存短码和业务数据之间的映射。
