package com.akarengin.pulseforge.project.dto;

import com.akarengin.pulseforge.project.entity.ProjectRole;
import jakarta.validation.constraints.NotNull;

public record ProjectRoleUpdateRequest(
        @NotNull(message = "Role is required") ProjectRole role
) {
}
