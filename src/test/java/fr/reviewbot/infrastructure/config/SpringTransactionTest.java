package fr.reviewbot.infrastructure.config;

import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Repository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionOperations;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Vérifie sur la vraie base qu'une {@link SQLException} annule la transaction (Spring ne le fait pas tout seul pour
 * une exception vérifiée) et qu'elle est bien relancée telle quelle. Ce test n'est volontairement pas
 * {@code @Transactional} : il doit voir la transaction réelle.
 */
@SpringBootTest
@ActiveProfiles("test")
class SpringTransactionTest {

    @Autowired
    private TransactionOperations operations;

    @Autowired
    private RepositoryStore repositories;

    private Repository newRepository(String fullName) {
        return Repository.create(ModalEnum.Platform.GITHUB, fullName, "https://github.com/" + fullName + ".git", null, null);
    }

    @Test
    void aSqlExceptionRollsBackAndIsRethrown() throws SQLException {
        var transaction = new SpringTransaction(operations);
        var boom = new SQLException("boum");

        var thrown = assertThrows(SQLException.class, () -> transaction.inTransaction(() -> {
            repositories.save(newRepository("acme/tx-rollback"));
            throw boom;
        }));

        assertEquals(boom, thrown);
        assertTrue(repositories.findByPlatformAndFullName(ModalEnum.Platform.GITHUB, "acme/tx-rollback").isEmpty());
    }

    @Test
    void aSuccessfulBlockIsCommittedAndReturnsItsResult() throws SQLException {
        var transaction = new SpringTransaction(operations);
        long id = 0;
        try {
            id = transaction.inTransaction(() -> repositories.save(newRepository("acme/tx-commit")).id());

            assertTrue(id > 0);
            assertTrue(repositories.findByPlatformAndFullName(ModalEnum.Platform.GITHUB, "acme/tx-commit").isPresent());
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        } finally {
            if (id > 0) {
                repositories.deleteById(id);
            }
        }
    }
}

