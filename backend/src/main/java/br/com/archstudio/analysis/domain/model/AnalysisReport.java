package br.com.archstudio.analysis.domain.model;

import java.util.List;

public record AnalysisReport(List<Finding> findings, List<RuleOutcome> outcomes, GraphMetrics metrics) {
}
