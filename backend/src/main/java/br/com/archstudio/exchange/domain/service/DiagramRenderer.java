package br.com.archstudio.exchange.domain.service;

import br.com.archstudio.shared.domain.model.ArchitectureModel;

/** Strategy that turns a model into the source of a diagram. */
@FunctionalInterface
public interface DiagramRenderer {

    String render(String title, ArchitectureModel model);
}
