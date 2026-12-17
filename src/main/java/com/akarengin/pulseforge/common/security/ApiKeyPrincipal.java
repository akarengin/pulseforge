package com.akarengin.pulseforge.common.security;

import java.util.UUID;

/**
 * Principal stored in SecurityContextHolder after API key authentication.
 * Contains the resolved project identity for the authenticated request.
 */
public record ApiKeyPrincipal(ProjectIdentity projectIdentity) {

    public UUID getWorkspaceId() { return projectIdentity.workspaceId(); }

    public UUID getProjectId() { return projectIdentity.projectId(); }
}
