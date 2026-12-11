package com.dev.lib.grpc;

import com.dev.lib.config.properties.AppSecurityProperties;
import com.dev.lib.entity.encrypt.EncryptionService;
import com.dev.lib.util.encrypt.EncryptUtil;
import com.dev.lib.util.encrypt.EncryptionServiceImpl;
import com.dev.lib.util.encrypt.factory.EncryptionStrategyFactory;
import com.dev.lib.util.encrypt.impl.AesGcmEncryptionStrategy;
import com.dev.lib.util.encrypt.impl.Base64EncryptionStrategy;
import com.dev.lib.util.encrypt.impl.CustomEncryptionStrategy;
import com.dev.lib.util.encrypt.impl.RSAEncryptionStrategy;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;

@AutoConfiguration
@ConditionalOnClass(name = "com.dev.lib.jpa.entity.encrypt.EncryptionListener")
@ConditionalOnMissingBean(EncryptionService.class)
@EnableConfigurationProperties(AppSecurityProperties.class)
@Import({EncryptionServiceImpl.class, EncryptionStrategyFactory.class, EncryptUtil.class,
        AesGcmEncryptionStrategy.class, Base64EncryptionStrategy.class,
        RSAEncryptionStrategy.class, CustomEncryptionStrategy.class})
public class GrpcPersistenceEncryptionAutoConfiguration {
}
