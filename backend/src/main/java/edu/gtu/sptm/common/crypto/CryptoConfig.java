package edu.gtu.sptm.common.crypto;

import edu.gtu.sptm.config.SptmProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CryptoConfig {

    @Bean
    AesGcmCipher aesGcmCipher(SptmProperties properties) {
        return AesGcmCipher.fromBase64(properties.crypto().key());
    }
}
