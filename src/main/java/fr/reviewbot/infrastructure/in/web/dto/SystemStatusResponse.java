package fr.reviewbot.infrastructure.in.web.dto;

import fr.reviewbot.application.port.in.SystemStatus;

import java.time.Instant;
import java.util.List;

/** État du système, tel qu'affiché par l'écran « Statut ». */
public record SystemStatusResponse(
        QueueResponse queue,
        List<FailureResponse> recentFailures,
        LlmResponse llm,
        SandboxResponse sandbox,
        DatabaseResponse database) {

    public record QueueResponse(long queued, long running, long failed, int maxConcurrency) {
    }

    public record FailureResponse(long reviewId, String repository, String prNumber, String message, Instant at) {
    }

    public record LlmResponse(boolean enabled, String state) {
    }

    public record SandboxResponse(boolean available, String state) {
    }

    public record DatabaseResponse(boolean ok) {
    }

    public static SystemStatusResponse from(SystemStatus s) {
        return new SystemStatusResponse(
                new QueueResponse(s.queue().queued(), s.queue().running(), s.queue().failed(),
                        s.queue().maxConcurrency()),
                s.recentFailures().stream()
                        .map(f -> new FailureResponse(f.reviewId(), f.repository(), f.prNumber(), f.message(), f.at()))
                        .toList(),
                new LlmResponse(s.llm().available(), s.llm().state()),
                new SandboxResponse(s.sandbox().available(), s.sandbox().state()),
                new DatabaseResponse(s.databaseOk()));
    }
}
