package br.com.archstudio.project.application.port.out;

import java.util.UUID;

/** Working architecture of a project, owned by the designer module. */
public interface ProjectWorkspace {

    /** Starts empty, or from an architecture template when {@code templateId} is informed. */
    void initialise(UUID projectId, String templateId);

    void copy(UUID sourceProjectId, UUID targetProjectId);
}
