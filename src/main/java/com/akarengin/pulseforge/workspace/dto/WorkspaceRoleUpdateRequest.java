package com.akarengin.pulseforge.workspace.dto;

import com.akarengin.pulseforge.workspace.entity.WorkspaceRole;
import jakarta.validation.constraints.NotNull;

public record WorkspaceRoleUpdateRequest(
        @NotNull(message = "Role is required") WorkspaceRole role
) {
}
