package fr.reviewbot.service;

import fr.reviewbot.application.port.out.ConnectionProbe;
import fr.reviewbot.application.port.out.RepositoryAccess;
import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.application.port.out.SecretCipher;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Repository;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectionCheckTest {

    private static final SecretCipher CIPHER = new SecretCipher() {
        @Override
        public String encrypt(String clearText) {
            return "enc:" + clearText;
        }

        @Override
        public String decrypt(String encrypted) {
            return encrypted.substring(4);
        }
    };

    private static RepositoryStore storeWith(Repository repository) {
        return new RepositoryStore() {
            @Override
            public Repository save(Repository r) {
                return r;
            }

            @Override
            public Optional<Repository> findById(long id) {
                return id == 1 ? Optional.of(repository) : Optional.empty();
            }

            @Override
            public Optional<Repository> findByPlatformAndFullName(ModalEnum.Platform platform, String fullName) {
                return Optional.empty();
            }

            @Override
            public List<Repository> findAll() {
                return List.of(repository);
            }

            @Override
            public void deleteById(long id) {
            }
        };
    }

    private static Repository repository(String encryptedToken) {
        return Repository.create(ModalEnum.Platform.GITHUB, "acme/shop", "https://github.com/acme/shop.git",
                encryptedToken, "enc:secret");
    }

    @Test
    void unknownRepositoryGivesNothing() throws InterruptedException {
        var check = new ConnectionCheck(storeWith(repository("enc:t")), CIPHER, access -> { });
        assertThat(check.test(99)).isEmpty();
    }

    @Test
    void successUsesTheDecryptedToken() throws InterruptedException {
        List<RepositoryAccess> seen = new ArrayList<>();
        ConnectionProbe probe = seen::add;
        var check = new ConnectionCheck(storeWith(repository("enc:ghp_abc")), CIPHER, probe);

        var result = check.test(1).orElseThrow();

        assertThat(result.ok()).isTrue();
        assertThat(result.message()).contains("acme/shop").doesNotContain("sans jeton");
        assertThat(seen).hasSize(1);
        assertThat(seen.getFirst().token()).isEqualTo("ghp_abc");
        assertThat(seen.getFirst().fullName()).isEqualTo("acme/shop");
    }

    @Test
    void missingTokenIsMentioned() throws InterruptedException {
        List<RepositoryAccess> seen = new ArrayList<>();
        var check = new ConnectionCheck(storeWith(repository("")), CIPHER, seen::add);

        var result = check.test(1).orElseThrow();

        assertThat(result.ok()).isTrue();
        assertThat(result.message()).contains("sans jeton");
        assertThat(seen.getFirst().token()).isEmpty();
    }

    @Test
    void platformFailureIsReportedNotThrown() throws InterruptedException {
        ConnectionProbe probe = access -> {
            throw new IOException("GitHub refuse le jeton (401)");
        };
        var check = new ConnectionCheck(storeWith(repository("enc:t")), CIPHER, probe);

        var result = check.test(1).orElseThrow();

        assertThat(result.ok()).isFalse();
        assertThat(result.message()).isEqualTo("GitHub refuse le jeton (401)");
    }

    @Test
    void failureWithoutMessageStillExplainsItself() throws InterruptedException {
        ConnectionProbe probe = access -> {
            throw new IOException();
        };
        var check = new ConnectionCheck(storeWith(repository("enc:t")), CIPHER, probe);

        assertThat(check.test(1).orElseThrow().message()).isEqualTo("IOException");
    }
}

