package com.dev.lib.storage;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

class BouncyCastleCompatibilityTest {

    @Test
    void shouldSignAndVerifyCertificateAcrossProviderPkixAndUtil() throws Exception {
        var provider = new BouncyCastleProvider();
        var generator = KeyPairGenerator.getInstance("RSA", provider);
        generator.initialize(2048);
        var keys = generator.generateKeyPair();
        var owner = new X500Name("CN=common-lib-compatibility");
        var certificate = new JcaX509v3CertificateBuilder(owner, BigInteger.ONE,
                Date.from(Instant.now().minusSeconds(60)), Date.from(Instant.now().plusSeconds(3600)),
                owner, keys.getPublic()).build(new JcaContentSignerBuilder("SHA256withRSA")
                .setProvider(provider).build(keys.getPrivate()));
        var parsed = new JcaX509CertificateConverter().setProvider(provider).getCertificate(certificate);
        parsed.verify(keys.getPublic(), provider);
        assertThat(parsed.getSubjectX500Principal().getName()).isEqualTo("CN=common-lib-compatibility");
    }
}
