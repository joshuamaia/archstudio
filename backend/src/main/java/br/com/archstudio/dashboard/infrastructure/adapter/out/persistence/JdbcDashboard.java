package br.com.archstudio.dashboard.infrastructure.adapter.out.persistence;

import br.com.archstudio.dashboard.application.port.in.ViewDashboard;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/** Plain SQL aggregation: a handful of indexed queries instead of loading aggregates from every module. */
@Repository
@Transactional(readOnly = true)
class JdbcDashboard implements ViewDashboard {

    private static final String CARD = """
            select p.id, p.name, p.category, p.status, p.favorite, p.current_version, p.updated_at,
                   (select count(*) from architecture_component c where c.project_id = p.id) as components,
                   (select s.overall from architecture_score s where s.project_id = p.id
                     order by s.created_at desc limit 1) as score
            from architecture_project p where p.status <> 'ARCHIVED' %s order by p.updated_at desc limit 6""";

    private final JdbcClient jdbc;

    JdbcDashboard(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Dashboard view() {
        return jdbc.sql("""
                with latest as (
                    select distinct on (project_id) project_id, execution_id, overall
                    from architecture_score order by project_id, created_at desc)
                select (select count(*) from architecture_project) as projects,
                       (select count(distinct project_id) from architecture_component) as architectures,
                       (select count(*) from architecture_version) as versions,
                       (select count(*) from architecture_component) as components,
                       (select count(*) from analysis_execution) as analyses,
                       (select count(*) from simulation_execution) as simulations,
                       (select round(avg(overall), 1) from latest) as average_score,
                       (select count(*) from analysis_finding f join latest l on l.execution_id = f.execution_id
                         where f.severity = 'CRITICAL') as critical_risks""")
                .query((rs, i) -> new Dashboard(rs.getLong("projects"), rs.getLong("architectures"), rs.getLong("versions"),
                        rs.getLong("components"), rs.getLong("analyses"), rs.getLong("simulations"),
                        nullable(rs, "average_score"), rs.getLong("critical_risks"), cards(""), cards("and p.favorite"),
                        simulations(), evolution(), governance())).single();
    }

    private Governance governance() {
        List<AttentionCard> latest = jdbc.sql("""
                select distinct on (a.project_id) a.project_id, p.name, a.resilience_score, a.governance_score, a.drift_score,
                       a.open_alerts, a.pending_reviews
                from governance_assessment a join architecture_project p on p.id = a.project_id
                where p.status <> 'ARCHIVED' order by a.project_id, a.created_at desc""")
                .query((rs, i) -> new AttentionCard(rs.getObject("project_id", UUID.class), rs.getString("name"),
                        nullable(rs, "resilience_score"), nullable(rs, "governance_score"), rs.getDouble("drift_score"),
                        rs.getInt("open_alerts"), rs.getInt("pending_reviews"))).list();
        return new Governance(latest.size(), average(latest, AttentionCard::resilience), average(latest, AttentionCard::governance),
                average(latest, AttentionCard::drift), latest.stream().mapToLong(AttentionCard::openAlerts).sum(),
                latest.stream().mapToLong(AttentionCard::pendingReviews).sum(),
                latest.stream().filter(c -> c.openAlerts() > 0).sorted(Comparator.comparingInt(AttentionCard::openAlerts).reversed()
                        .thenComparing(AttentionCard::name)).limit(5).toList());
    }

    private static Double average(List<AttentionCard> cards, Function<AttentionCard, Double> value) {
        var statistics = cards.stream().map(value).filter(Objects::nonNull).mapToDouble(v -> v).summaryStatistics();
        return statistics.getCount() == 0 ? null : Math.round(statistics.getAverage() * 10) / 10.0;
    }

    private List<ProjectCard> cards(String filter) {
        return jdbc.sql(CARD.formatted(filter)).query((rs, i) -> new ProjectCard(rs.getObject("id", UUID.class),
                rs.getString("name"), rs.getString("category"), rs.getString("status"), rs.getBoolean("favorite"),
                rs.getInt("current_version"), rs.getInt("components"), nullable(rs, "score"),
                rs.getTimestamp("updated_at").toInstant())).list();
    }

    private List<SimulationCard> simulations() {
        return jdbc.sql("""
                select e.id, e.project_id, p.name as project_name, e.name, e.status, e.created_at,
                       (e.summary ->> 'availability')::numeric as availability
                from simulation_execution e join architecture_project p on p.id = e.project_id
                order by e.created_at desc limit 5""")
                .query((rs, i) -> new SimulationCard(rs.getObject("id", UUID.class), rs.getObject("project_id", UUID.class),
                        rs.getString("project_name"), rs.getString("name"), rs.getString("status"),
                        nullable(rs, "availability"), rs.getTimestamp("created_at").toInstant())).list();
    }

    private List<EvolutionPoint> evolution() {
        return jdbc.sql("""
                with daily as (
                    select distinct on (created_at::date, project_id) created_at::date as day, overall,
                           count(*) over (partition by created_at::date, project_id) as analyses
                    from architecture_score where created_at > now() - interval '90 days'
                    order by created_at::date, project_id, created_at desc)
                select day, round(avg(overall), 1) as average, sum(analyses) as analyses
                from daily group by day order by day""")
                .query((rs, i) -> new EvolutionPoint(rs.getDate("day").toLocalDate(), rs.getDouble("average"),
                        rs.getInt("analyses"))).list();
    }

    private static Double nullable(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }
}
