//package com.dev.lib.cloud.config;
//
//import com.fasterxml.jackson.annotation.JsonAutoDetect;
//import com.dev.lib.config.JacksonSupport;
//import org.apache.dubbo.common.extension.Activate;
//import org.apache.dubbo.common.json.impl.AbstractJsonUtilImpl;
//import org.apache.dubbo.metadata.MetadataInfo;
//import tools.jackson.core.JacksonException;
//import tools.jackson.databind.JsonNode;
//import tools.jackson.databind.MapperFeature;
//import tools.jackson.databind.json.JsonMapper;
//
//import java.lang.reflect.Type;
//import java.util.List;
//
//@Activate(order = 100, onClass = "tools.jackson.databind.json.JsonMapper")
//public class Jackson3JsonUtil extends AbstractJsonUtilImpl {
//
//    private static final JsonMapper JSON_MAPPER = createJsonMapper();
//
//    private static JsonMapper createJsonMapper() {
//
//        JsonMapper.Builder builder = JsonMapper.builder()
//                .enable(MapperFeature.PROPAGATE_TRANSIENT_MARKER)
//                .enable(MapperFeature.ALLOW_FINAL_FIELDS_AS_MUTATORS)
//                .addMixIn(MetadataInfo.class, MetadataInfoMixin.class)
//                .addMixIn(MetadataInfo.ServiceInfo.class, ServiceInfoMixin.class);
//        JacksonSupport.customize(builder);
//        return builder.build();
//    }
//
//    @Override
//    public String getName() {
//
//        return "jackson3";
//    }
//
//    @Override
//    public boolean isJson(String json) {
//
//        try {
//            JsonNode node = JSON_MAPPER.readTree(json);
//            return node != null && (node.isObject() || node.isArray());
//        } catch (JacksonException e) {
//            return false;
//        }
//    }
//
//    @Override
//    public <T> T toJavaObject(String json, Type type) {
//
//        try {
//            return JSON_MAPPER.readValue(json, JSON_MAPPER.constructType(type));
//        } catch (JacksonException e) {
//            throw new IllegalArgumentException("Failed to deserialize Dubbo JSON", e);
//        }
//    }
//
//    @Override
//    public <T> List<T> toJavaList(String json, Class<T> type) {
//
//        try {
//            return JSON_MAPPER.readValue(
//                    json,
//                    JSON_MAPPER.getTypeFactory().constructCollectionType(List.class, type)
//            );
//        } catch (JacksonException e) {
//            throw new IllegalArgumentException("Failed to deserialize Dubbo JSON list", e);
//        }
//    }
//
//    @Override
//    public String toJson(Object value) {
//
//        try {
//            return JSON_MAPPER.writeValueAsString(value);
//        } catch (JacksonException e) {
//            throw new IllegalArgumentException("Failed to serialize Dubbo JSON", e);
//        }
//    }
//
//    @Override
//    public String toPrettyJson(Object value) {
//
//        try {
//            return JSON_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value);
//        } catch (JacksonException e) {
//            throw new IllegalArgumentException("Failed to serialize pretty Dubbo JSON", e);
//        }
//    }
//
//    @Override
//    public Object convertObject(Object value, Type type) {
//
//        return JSON_MAPPER.convertValue(value, JSON_MAPPER.constructType(type));
//    }
//
//    @Override
//    public Object convertObject(Object value, Class<?> type) {
//
//        return JSON_MAPPER.convertValue(value, type);
//    }
//
//    @JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY)
//    private abstract static class MetadataInfoMixin {
//    }
//
//    @JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY)
//    private abstract static class ServiceInfoMixin {
//    }
//}
