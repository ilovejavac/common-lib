package org.redisson.spring.data.connection;

import org.junit.jupiter.api.Test;
import org.redisson.client.codec.ByteArrayCodec;
import org.redisson.client.codec.Codec;
import org.redisson.client.protocol.RedisCommand;
import org.springframework.data.redis.connection.json.JsonPath;
import org.springframework.data.redis.connection.json.JsonSetCondition;
import org.springframework.data.redis.connection.json.JsonType;
import org.springframework.data.redis.connection.json.JsonValue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class SpringData42JsonCommandsTest {

    @Test
    void shouldEncodeJsonCommandsAndDecodeResponses() {
        var connection = mock(RedissonConnection.class);
        var command = new AtomicReference<RedisCommand<?>>();
        var arguments = new AtomicReference<Object[]>();
        var response = new AtomicReference<Object>();
        doAnswer(invocation -> {
            command.set(invocation.getArgument(2));
            Object[] raw = invocation.getRawArguments();
            arguments.set((Object[]) raw[3]);
            return response.get();
        }).when(connection).write(any(byte[].class), any(Codec.class), any(RedisCommand.class), any(Object[].class));
        doAnswer(invocation -> {
            command.set(invocation.getArgument(2));
            arguments.set((Object[]) invocation.getRawArguments()[3]);
            return response.get();
        }).when(connection).read(any(byte[].class), any(Codec.class), any(RedisCommand.class), any(Object[].class));
        var json = new SpringData42JsonCommands(connection);
        byte[] key = "json:test".getBytes(StandardCharsets.UTF_8);
        response.set(true);
        assertThat(json.jsonSet(key, JsonPath.root(), JsonValue.raw("{\"value\":1}"),
                JsonSetCondition.ifPathNotExists())).isTrue();
        assertThat(command.get().getName()).isEqualTo("JSON.SET");
        assertThat(arguments.get()).containsExactly(key, "$", JsonValue.raw("{\"value\":1}").asBytes(), "NX");
        response.set(null);
        assertThat(json.jsonSet(key, JsonPath.root(), JsonValue.nullValue(), JsonSetCondition.ifPathExists())).isNull();
        assertThat(arguments.get()[3]).isEqualTo("XX");
        response.set(List.of(2L));
        assertThat(json.jsonArrInsert(key, JsonPath.raw("$.values"), 0, JsonValue.of(42))).containsExactly(2L);
        assertThat(arguments.get()).containsExactly(key, "$.values", 0, JsonValue.of(42).asBytes());
        byte[] body = "[42]".getBytes(StandardCharsets.UTF_8);
        response.set(body);
        assertThat(json.jsonGet(key, JsonPath.raw("$.values"))).isEqualTo(body);
        assertThat(command.get().getName()).isEqualTo("JSON.GET");
        response.set(null);
        json.jsonToggle(key, JsonPath.raw("$.enabled"));
        assertThat(command.get().getReplayMultiDecoder().decode(Arrays.asList(1L, 0L, null), null))
                .isEqualTo(Arrays.asList(true, false, null));
        json.jsonType(key, JsonPath.root());
        assertThat(command.get().getReplayMultiDecoder().decode(List.of("integer", "object", "null"), null))
                .isEqualTo(List.of(JsonType.NUMBER, JsonType.OBJECT, JsonType.NULL));
        assertThat(json.jsonMGet(JsonPath.root())).isEmpty();
    }
}
