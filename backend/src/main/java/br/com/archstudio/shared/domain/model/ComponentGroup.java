package br.com.archstudio.shared.domain.model;

import java.util.UUID;

/** Visual boundary (domain, network zone, cluster) around a set of components. */
public record ComponentGroup(UUID id, String name, String color, double x, double y, double width, double height) {
}
