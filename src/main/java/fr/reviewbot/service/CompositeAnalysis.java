package fr.reviewbot.service;

import fr.reviewbot.application.port.out.ReviewAnalysis;
import fr.reviewbot.application.port.out.ReviewContext;
import fr.reviewbot.domain.model.Finding;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Lance plusieurs analyses l'une après l'autre et réunit leurs résultats, sans doublon d'empreinte. */
public final class CompositeAnalysis implements ReviewAnalysis {

    private final List<ReviewAnalysis> parts;

    public CompositeAnalysis(List<ReviewAnalysis> parts) {
        this.parts = List.copyOf(Objects.requireNonNull(parts, "parts"));
    }

    /** Les analyses réunies, dans l'ordre d'exécution. */
    public List<ReviewAnalysis> parts() {
        return parts;
    }

    @Override
    public List<Finding> analyze(ReviewContext context) throws IOException, InterruptedException, SQLException {
        List<Finding> all = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (var part : parts) {
            for (Finding finding : part.analyze(context)) {
                if (seen.add(finding.fingerprint())) {
                    all.add(finding);
                }
            }
        }
        return all;
    }
}
