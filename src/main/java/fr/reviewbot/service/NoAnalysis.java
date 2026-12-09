package fr.reviewbot.service;

import fr.reviewbot.application.port.out.ReviewAnalysis;
import fr.reviewbot.application.port.out.ReviewContext;
import fr.reviewbot.domain.model.Finding;

import java.util.List;

/** Analyse vide, utilisée tant que les outils ne sont pas branchés : la revue se termine sans problème. */
public final class NoAnalysis implements ReviewAnalysis {

    @Override
    public List<Finding> analyze(ReviewContext context) {
        return List.of();
    }
}
