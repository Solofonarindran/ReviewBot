package fr.reviewbot.infrastructure.config;

import fr.reviewbot.application.port.out.SecretCipher;
import fr.reviewbot.application.port.out.SecretGenerator;
import fr.reviewbot.infrastructure.out.crypto.RandomSecretGenerator;
import org.springframework.beans.factory.annotation.Value;
import fr.reviewbot.infrastructure.out.crypto.AesGcmSecretCipher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

/**
 * Chiffrement des secrets stockés en base.
 * La phrase secrète vient de la propriété reviewbot.security.secret-key (variable d'environnement
 * REVIEWBOT_SECURITY_SECRET_KEY). La valeur de développement est dans reviewbot-security.properties :
 * à remplacer en production.
 */
@Configuration(proxyBeanMethods = false)
@PropertySource("classpath:reviewbot-security.properties")
class SecurityConfig {

    private static final System.Logger LOGGER = System.getLogger(SecurityConfig.class.getName());
    private static final String DEVELOPMENT_KEY = "change-me-in-production";

    @Bean
    SecretCipher secretCipher(@Value("${reviewbot.security.secret-key}") String passphrase) {
        if (DEVELOPMENT_KEY.equals(passphrase)) {
            LOGGER.log(System.Logger.Level.WARNING,
                    "reviewbot.security.secret-key a la valeur de développement : à changer en production");
        }
        return new AesGcmSecretCipher(passphrase);
    }

    @Bean
    SecretGenerator secretGenerator() {
        return new RandomSecretGenerator();
    }
}

