package br.com.archstudio.scoring.application.port.out;

import br.com.archstudio.scoring.application.port.in.ScoreArchitecture.StoredScore;

import java.util.List;
import java.util.UUID;

public interface ScoreRepository {

    void insert(UUID projectId, StoredScore score);

    List<StoredScore> findByProject(UUID projectId, int limit);
}
