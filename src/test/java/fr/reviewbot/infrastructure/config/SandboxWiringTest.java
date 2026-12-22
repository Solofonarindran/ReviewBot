package fr.reviewbot.infrastructure.config;

import fr.reviewbot.application.port.out.RepositoryCloner;
import fr.reviewbot.application.port.out.SandboxPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class SandboxWiringTest {

    @Autowired
    SandboxPort sandbox;

    @Autowired
    RepositoryCloner cloner;

    @Test
    void theSandboxAndTheClonerAreWired() {
        assertThat(sandbox).isNotNull();
        assertThat(cloner).isNotNull();
        assertThat(sandbox.state()).isNotBlank();
    }
}

