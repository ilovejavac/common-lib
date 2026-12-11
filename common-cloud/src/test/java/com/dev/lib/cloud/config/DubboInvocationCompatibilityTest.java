package com.dev.lib.cloud.config;

import org.apache.dubbo.config.ApplicationConfig;
import org.apache.dubbo.config.ReferenceConfig;
import org.apache.dubbo.config.RegistryConfig;
import org.apache.dubbo.config.ServiceConfig;
import org.apache.dubbo.rpc.model.FrameworkModel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DubboInvocationCompatibilityTest {

    @Test
    void shouldExportInvokeAndDestroyAnInProcessService() {
        var framework = new FrameworkModel();
        var application = framework.newApplication();
        var module = application.newModule();
        var applicationConfig = new ApplicationConfig("commonlib-compatibility");
        applicationConfig.setQosEnable(false);
        application.getApplicationConfigManager().setApplication(applicationConfig);
        var service = new ServiceConfig<EchoService>(module);
        var reference = new ReferenceConfig<EchoService>(module);
        try {
            service.setInterface(EchoService.class);
            service.setRef(value -> "echo:" + value);
            service.setScope("local");
            service.setRegistry(new RegistryConfig("N/A"));
            service.export();
            reference.setInterface(EchoService.class);
            reference.setInjvm(true);
            reference.setCheck(false);
            assertThat(reference.get().echo("boot4")).isEqualTo("echo:boot4");
        } finally {
            reference.destroy();
            service.unexport();
            framework.destroy();
        }
    }

    public interface EchoService {
        String echo(String value);
    }
}
