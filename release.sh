#!/usr/bin/env bash
set -euo pipefail

usage() {
    cat <<'EOF'
用法：./release.sh [--dry-run] [-- Maven参数...]

构建所有模块、运行测试、GPG 签名、上传 Maven Central，并等待 PUBLISHED。
不执行任何 Git 操作，不修改版本号。

  --dry-run   仅显示发布命令，不执行构建或上传
  -h, --help  显示帮助
  --          后续参数传给 Maven，例如：-- -s /path/to/settings.xml

RELEASE_WAIT_SECONDS 可设置发布等待时间，默认 1800 秒。
EOF
}

dry_run=false
maven_arguments=()
while (($#)); do
    case "$1" in
        --dry-run) dry_run=true; shift ;;
        -h|--help) usage; exit 0 ;;
        --) shift; maven_arguments=("$@"); break ;;
        *) printf '未知参数：%s\n' "$1" >&2; usage >&2; exit 2 ;;
    esac
done

wait_seconds="${RELEASE_WAIT_SECONDS:-1800}"
if [[ ! "$wait_seconds" =~ ^[1-9][0-9]*$ ]]; then
    printf 'RELEASE_WAIT_SECONDS 必须是正整数。\n' >&2
    exit 2
fi

project_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
cd "$project_root"
command_arguments=(
    mvn -B -ntp clean deploy
    -Dgpg.skip=false
    -Dcentral.autoPublish=true
    -DwaitUntil=PUBLISHED
    "-DwaitMaxTime=$wait_seconds"
    -DwaitPollingInterval=30
    "-DdeploymentName=common-lib-$(date +%Y%m%d-%H%M%S)"
    ${maven_arguments[@]+"${maven_arguments[@]}"}
)

if [[ "$dry_run" == true ]]; then
    printf '工作目录：%s\n命令：' "$project_root"
    printf '%q ' "${command_arguments[@]}"
    printf '\n'
    exit 0
fi

for executable in mvn gpg; do
    if ! command -v "$executable" >/dev/null 2>&1; then
        printf '缺少命令：%s\n' "$executable" >&2
        exit 127
    fi
done

mkdir -p log
log_file="$project_root/log/release-$(date +%Y%m%d-%H%M%S)-$$.log"
printf '开始发布，日志：%s\n' "$log_file"
if "${command_arguments[@]}" 2>&1 | tee "$log_file"; then
    printf '发布完成：Central 已确认 PUBLISHED。\n'
else
    exit_code=$?
    printf '发布未完成，退出码：%s。请查看日志：%s\n' "$exit_code" "$log_file" >&2
    printf '若已经上传，请先在 Central 查看该 deployment 的状态，避免重复上传。\n' >&2
    exit "$exit_code"
fi
