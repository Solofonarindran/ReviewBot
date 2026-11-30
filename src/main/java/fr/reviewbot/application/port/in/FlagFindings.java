package fr.reviewbot.application.port.in;

/** Port entrant : signaler un problème comme faux positif. */
public interface FlagFindings {

    FlagResult flag(long findingId, String flaggedBy, String reason) throws Exception;

    /** Retire le signalement. Vrai s'il existait. */
    boolean unflag(long findingId) throws Exception;
}

