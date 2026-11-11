//package com.dev.lib.cloud.config;
//
//import org.apache.dubbo.common.URL;
//import org.apache.dubbo.metadata.MetadataInfo;
//import org.apache.dubbo.rpc.model.ApplicationModel;
//import org.apache.dubbo.rpc.model.FrameworkModel;
//import org.junit.jupiter.api.Test;
//
//import static org.assertj.core.api.Assertions.assertThat;
//
//class Jackson3JsonUtilTest {
//
//    @Test
//    void shouldIgnoreTransientDubboMetadataPropertiesWhenSerializing() {
//
//        FrameworkModel frameworkModel = new FrameworkModel();
//        try {
//            ApplicationModel applicationModel = frameworkModel.newApplication();
//            URL url = URL.valueOf(
//                            "dubbo://127.0.0.1:20880/com.dev.lib.security.service.AuthenticateService"
//                                    + "?application=demo&side=provider&methods=sayHello"
//                    )
//                    .setScopeModel(applicationModel);
//            MetadataInfo metadataInfo = new MetadataInfo("demo");
//            metadataInfo.addService(url);
//
//            Jackson3JsonUtil jsonUtil = new Jackson3JsonUtil();
//            String json = jsonUtil.toJson(metadataInfo);
//
//            assertThat(json)
//                    .contains("\"app\":\"demo\"")
//                    .contains("com.dev.lib.security.service.AuthenticateService")
//                    .doesNotContain("exportedServiceURLs")
//                    .doesNotContain("applicationModel");
//
//            MetadataInfo restored = jsonUtil.toJavaObject(json, MetadataInfo.class);
//            restored.init();
//
//            assertThat(restored.getApp()).isEqualTo("demo");
//            assertThat(restored.getServices()).containsOnlyKeys(
//                    "com.dev.lib.security.service.AuthenticateService:dubbo"
//            );
//            assertThat(restored.getServiceInfo("com.dev.lib.security.service.AuthenticateService:dubbo"))
//                    .isNotNull();
//        } finally {
//            frameworkModel.destroy();
//        }
//    }
//}
