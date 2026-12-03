package fr.reviewbot.infrastructure.config;

import fr.reviewbot.service.PullRequestService;
import org.springframework.transaction.support.TransactionOperations;

import java.util.Objects;
import java.util.function.Supplier;

/** Fait le lien entre le besoin de transaction du service et le gestionnaire de transactions de Spring. */
final class SpringTransaction implements PullRequestService.Transaction {

    private final TransactionOperations operations;

    SpringTransaction(TransactionOperations operations) {
        this.operations = Objects.requireNonNull(operations, "operations");
    }

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        return operations.execute(status -> work.get());
    }
}