package com.akarengin.pulseforge.workspace.mapper;

import com.akarengin.pulseforge.workspace.dto.WorkspaceResponse;
import com.akarengin.pulseforge.workspace.entity.Workspace;
import org.springframework.stereotype.Component;

@Component
public class WorkspaceMapper {

    public WorkspaceResponse toResponse(Workspace workspace) {
        return new WorkspaceResponse(
                workspace.getId(),
                workspace.getName(),
                workspace.getCreatedAt(),
                workspace.getUpdatedAt()
        );
    }
}
