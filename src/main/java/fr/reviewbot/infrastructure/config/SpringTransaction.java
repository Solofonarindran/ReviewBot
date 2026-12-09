package fr.reviewbot.infrastructure.config;

import fr.reviewbot.service.PullRequestService;
import org.springframework.transaction.support.TransactionOperations;

import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;


/** Fait le lien entre le besoin de transaction du service et le gestionnaire de transactions de Spring. */
final class SpringTransaction implements PullRequestService.Transaction {

    private final TransactionOperations operations;

    SpringTransaction(TransactionOperations operations) {
        this.operations = Objects.requireNonNull(operations, "operations");
    }

    @Override
    public <T> T inTransaction(Work<T> work) throws SQLException, InterruptedException {
        var sqlFailure = new AtomicReference<SQLException>();
        var interruption = new AtomicReference<InterruptedException>();
        Optional<T> result = operations.execute(status -> {
            try {
                return Optional.of(work.run());
            } catch (SQLException e) {
                status.setRollbackOnly();
                sqlFailure.set(e);
                return Optional.empty();
            } catch (InterruptedException e) {
                status.setRollbackOnly();
                interruption.set(e);
                return Optional.empty();
            }
        });
        if (sqlFailure.get() != null) {
            throw sqlFailure.get();
        }
        if (interruption.get() != null) {
            throw interruption.get();
        }
        return result.orElseThrow();
    }
}