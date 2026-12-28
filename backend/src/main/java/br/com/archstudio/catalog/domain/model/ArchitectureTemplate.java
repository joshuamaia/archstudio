package br.com.archstudio.catalog.domain.model;

import br.com.archstudio.shared.domain.model.ArchitectureModel;

import java.util.List;
import java.util.Map;

/** A ready-made architecture. {@code antipattern} marks the deliberately flawed educational examples. */
public record ArchitectureTemplate(String id, int position, boolean antipattern, Map<String, Guide> guides,
                                   ArchitectureModel model) {

    /** Descriptive content in one language. */
    public record Guide(String name, String description, List<String> requirements, List<String> advantages,
                        List<String> disadvantages, List<String> tradeOffs, List<String> recommended,
                        List<String> notRecommended) {
    }
}
