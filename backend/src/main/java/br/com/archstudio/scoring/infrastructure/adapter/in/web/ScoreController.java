package br.com.archstudio.scoring.infrastructure.adapter.in.web;

import br.com.archstudio.analysis.domain.model.QualityDimension;
import br.com.archstudio.scoring.application.port.in.ScoreArchitecture;
import br.com.archstudio.scoring.application.port.in.ScoreArchitecture.StoredScore;
import br.com.archstudio.scoring.domain.model.ArchitectureScore.DimensionScore;
import br.com.archstudio.scoring.domain.model.ScoreWeights;
import br.com.archstudio.shared.application.port.SettingsStore;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Scores and settings")
class ScoreController {

    record ScoreResponse(UUID id, UUID executionId, Integer versionNumber, Instant createdAt, double overall,
                         double coverage, List<DimensionScore> dimensions) {
        static ScoreResponse of(StoredScore s) {
            return new ScoreResponse(s.id(), s.executionId(), s.versionNumber(), s.createdAt(), s.score().overall(),
                    s.score().coverage(), s.score().dimensions());
        }
    }

    private final ScoreArchitecture scores;
    private final SettingsStore settings;

    ScoreController(ScoreArchitecture scores, SettingsStore settings) {
        this.scores = scores;
        this.settings = settings;
    }

    @GetMapping("/projects/{projectId}/scores")
    List<ScoreResponse> history(@PathVariable UUID projectId, @RequestParam(defaultValue = "30") int limit) {
        return scores.history(projectId, Math.clamp(limit, 1, 100)).stream().map(ScoreResponse::of).toList();
    }

    @GetMapping("/settings")
    Map<String, Object> settings() {
        return settings.all();
    }

    @GetMapping("/settings/score-weights")
    Map<QualityDimension, Double> weights() {
        return scores.weights().values();
    }

    @PutMapping("/settings/score-weights")
    Map<QualityDimension, Double> changeWeights(@RequestBody Map<QualityDimension, Double> request) {
        return scores.changeWeights(new ScoreWeights(request)).values();
    }
}
