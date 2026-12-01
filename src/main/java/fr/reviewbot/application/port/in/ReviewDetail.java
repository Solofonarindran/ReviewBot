package fr.reviewbot.application.port.in;

import fr.reviewbot.domain.model.AnalysisRun;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Review;

import java.util.List;
import java.util.Map;

/**
 * Une revue avec ses exécutions d'outils et le décompte de ses problèmes visibles.
 *
 * @param review           la revue
 * @param runs             exécutions d'outils, dans l'ordre de création
 * @param findingsBySeverity nombre de problèmes (non fusionnés) par gravité, toutes les gravités présentes
 */
public record ReviewDetail(Review review, List<AnalysisRun> runs, Map<ModalEnum.Severity, Long> findingsBySeverity) {

    public ReviewDetail {
        runs = List.copyOf(runs);
        findingsBySeverity = Map.copyOf(findingsBySeverity);
    }
}
