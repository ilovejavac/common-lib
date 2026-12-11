package org.redisson.spring.data.connection;

import org.redisson.client.codec.ByteArrayCodec;
import org.redisson.client.codec.StringCodec;
import org.redisson.client.protocol.RedisCommand;
import org.redisson.client.protocol.convertor.BooleanReplayConvertor;
import org.redisson.client.protocol.decoder.ObjectListReplayDecoder;
import org.springframework.data.redis.connection.RedisJsonCommands;
import org.springframework.data.redis.connection.json.JsonPath;
import org.springframework.data.redis.connection.json.JsonSetCondition;
import org.springframework.data.redis.connection.json.JsonType;
import org.springframework.data.redis.connection.json.JsonValue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class SpringData42JsonCommands implements RedisJsonCommands {

    private final RedissonConnection connection;

    public SpringData42JsonCommands(RedissonConnection connection) {
        this.connection = connection;
    }

    private List<Object> parameters(byte[] key, JsonPath path, Object... values) {
        var parameters = new ArrayList<Object>();
        parameters.add(key);
        parameters.add(path.asString());
        for (Object value : values) {
            parameters.add(value instanceof JsonValue json ? json.asBytes() : value);
        }
        return parameters;
    }

    private List<Long> numbers(String command, byte[] key, JsonPath path, Object... values) {
        return connection.write(key, ByteArrayCodec.INSTANCE,
                new RedisCommand<List<Long>>(command, new ObjectListReplayDecoder<>()),
                parameters(key, path, values).toArray());
    }

    @Override
    public List<Long> jsonArrAppend(byte[] key, JsonPath path, JsonValue... values) {
        return numbers("JSON.ARRAPPEND", key, path, (Object[]) values);
    }

    @Override
    public List<Long> jsonArrIndex(byte[] key, JsonPath path, JsonValue value) {
        return numbers("JSON.ARRINDEX", key, path, value);
    }

    @Override
    public List<Long> jsonArrInsert(byte[] key, JsonPath path, int index, JsonValue... values) {
        var arguments = new ArrayList<Object>();
        arguments.add(index);
        arguments.addAll(Arrays.asList(values));
        return numbers("JSON.ARRINSERT", key, path, arguments.toArray());
    }

    @Override
    public List<Long> jsonArrLen(byte[] key, JsonPath path) {
        return numbers("JSON.ARRLEN", key, path);
    }

    @Override
    public List<Long> jsonArrTrim(byte[] key, JsonPath path, int start, int stop) {
        return numbers("JSON.ARRTRIM", key, path, start, stop);
    }

    @Override
    public Long jsonClear(byte[] key, JsonPath path) {
        return connection.write(key, ByteArrayCodec.INSTANCE, new RedisCommand<Long>("JSON.CLEAR"),
                parameters(key, path).toArray());
    }

    @Override
    public Long jsonDel(byte[] key, JsonPath path) {
        return connection.write(key, ByteArrayCodec.INSTANCE, new RedisCommand<Long>("JSON.DEL"),
                parameters(key, path).toArray());
    }

    @Override
    public byte[] jsonGet(byte[] key, JsonPath... paths) {
        var arguments = new ArrayList<Object>();
        arguments.add(key);
        for (JsonPath path : paths) arguments.add(path.asString());
        return connection.read(key, ByteArrayCodec.INSTANCE, new RedisCommand<byte[]>("JSON.GET"), arguments.toArray());
    }

    @Override
    public Boolean jsonMerge(byte[] key, JsonPath path, JsonValue value) {
        return connection.write(key, StringCodec.INSTANCE,
                new RedisCommand<Boolean>("JSON.MERGE", new BooleanReplayConvertor()),
                parameters(key, path, value).toArray());
    }

    @Override
    public List<byte[]> jsonMGet(JsonPath path, byte[]... keys) {
        if (keys.length == 0) return List.of();
        var arguments = new ArrayList<Object>(Arrays.asList(keys));
        arguments.add(path.asString());
        return connection.read(keys[0], ByteArrayCodec.INSTANCE,
                new RedisCommand<List<byte[]>>("JSON.MGET", new ObjectListReplayDecoder<>()), arguments.toArray());
    }

    @Override
    public Boolean jsonSet(byte[] key, JsonPath path, JsonValue value, JsonSetCondition condition) {
        var arguments = parameters(key, path, value);
        switch (condition.getPathCondition()) {
            case IF_PATH_NOT_EXISTS -> arguments.add("NX");
            case IF_PATH_EXISTS -> arguments.add("XX");
            default -> { }
        }
        return connection.write(key, StringCodec.INSTANCE,
                new RedisCommand<Boolean>("JSON.SET", new BooleanReplayConvertor()), arguments.toArray());
    }

    @Override
    public List<Long> jsonStrAppend(byte[] key, JsonPath path, String value) {
        return numbers("JSON.STRAPPEND", key, path, JsonValue.of(value));
    }

    @Override
    public List<Long> jsonStrLen(byte[] key, JsonPath path) {
        return numbers("JSON.STRLEN", key, path);
    }

    @Override
    public List<Boolean> jsonToggle(byte[] key, JsonPath path) {
        return connection.write(key, ByteArrayCodec.INSTANCE,
                new RedisCommand<List<Boolean>>("JSON.TOGGLE", (parts, state) -> parts.stream()
                        .map(value -> value == null ? null : ((Number) value).longValue() != 0).toList()),
                parameters(key, path).toArray());
    }

    @Override
    public List<JsonType> jsonType(byte[] key, JsonPath path) {
        return connection.read(key, StringCodec.INSTANCE,
                new RedisCommand<List<JsonType>>("JSON.TYPE", (parts, state) -> parts.stream()
                        .map(value -> value == null ? null : switch (value.toString()) {
                            case "integer", "number" -> JsonType.NUMBER;
                            default -> JsonType.valueOf(value.toString().toUpperCase(Locale.ROOT));
                        }).toList()), parameters(key, path).toArray());
    }
}
