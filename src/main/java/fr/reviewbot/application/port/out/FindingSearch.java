package fr.reviewbot.application.port.out;

import fr.reviewbot.domain.model.FindingFilter;
import fr.reviewbot.domain.model.FindingView;
import fr.reviewbot.domain.model.SourceStat;

import java.sql.SQLException;
import java.util.List;

/** Port sortant : recherche de problèmes avec leur signalement, et statistiques par source. */
public interface FindingSearch {

    /** Problèmes correspondant aux critères, les plus graves d'abord, puis par fichier et par ligne. */
    List<FindingView> searchViews(FindingFilter filter, int limit, int offset) throws SQLException;

    /** Nombre total de problèmes correspondant aux critères. */
    long count(FindingFilter filter) throws SQLException;

    /** Pour chaque source, nombre de problèmes visibles et nombre de faux positifs signalés. */
    List<SourceStat> countBySource() throws SQLException;
}
