package com.akarengin.pulseforge.project.service;

import com.akarengin.pulseforge.common.security.UserPrincipal;
import com.akarengin.pulseforge.project.entity.ProjectMembership;
import com.akarengin.pulseforge.project.entity.ProjectRole;
import com.akarengin.pulseforge.project.repository.ProjectMembershipRepository;
import com.akarengin.pulseforge.project.repository.ProjectRepository;
import com.akarengin.pulseforge.common.security.ApiKeyPrincipal;
import com.akarengin.pulseforge.workspace.entity.WorkspaceRole;
import com.akarengin.pulseforge.workspace.repository.WorkspaceMembershipRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/**
 * Database-backed project authorization policy.
 *
 * Current workspace and project memberships are checked for every operation. This
 * prevents stale project memberships from granting access after workspace removal.
 */
@Service("projectAuthorizationService")
public class ProjectAuthorizationService {

    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository projectMembershipRepository;
    private final WorkspaceMembershipRepository workspaceMembershipRepository;

    public ProjectAuthorizationService(ProjectRepository projectRepository,
                                       ProjectMembershipRepository projectMembershipRepository,
                                       WorkspaceMembershipRepository workspaceMembershipRepository) {
        this.projectRepository = projectRepository;
        this.projectMembershipRepository = projectMembershipRepository;
        this.workspaceMembershipRepository = workspaceMembershipRepository;
    }

    public boolean canCreateProject(UUID workspaceId, Object principal) {
        return isWorkspaceAdministrator(workspaceId, principal);
    }

    public boolean canReadProject(UUID workspaceId, UUID projectId, Object principal) {
        if (principal instanceof ApiKeyPrincipal) {
            return false;
        }
        if (!projectBelongsToWorkspace(workspaceId, projectId)) {
            return false;
        }
        if (isWorkspaceAdministrator(workspaceId, principal)) {
            return true;
        }

        return currentUserId(principal)
                .filter(userId -> hasWorkspaceMembership(workspaceId, userId))
                .flatMap(userId -> projectMembershipRepository
                        .findByProject_IdAndUser_Id(projectId, userId))
                .isPresent();
    }

    public boolean canDeleteProject(UUID workspaceId, UUID projectId, Object principal) {
        return projectBelongsToWorkspace(workspaceId, projectId)
                && isWorkspaceAdministrator(workspaceId, principal);
    }

    public boolean canReadProjectMembers(UUID workspaceId, UUID projectId, Object principal) {
        return canManageProjectMembers(workspaceId, projectId, principal);
    }

    public boolean canManageProjectMembers(UUID workspaceId, UUID projectId, Object principal) {
        if (!projectBelongsToWorkspace(workspaceId, projectId)) {
            return false;
        }
        if (isWorkspaceAdministrator(workspaceId, principal)) {
            return true;
        }

        return hasProjectRole(workspaceId, projectId, principal, ProjectRole.MANAGER);
    }

    public boolean canAssignProjectRole(UUID workspaceId, UUID projectId,
                                        ProjectRole requestedRole, Object principal) {
        if (requestedRole == null || !projectBelongsToWorkspace(workspaceId, projectId)) {
            return false;
        }
        if (isWorkspaceAdministrator(workspaceId, principal)) {
            return true;
        }

        return (requestedRole == ProjectRole.CONTRIBUTOR || requestedRole == ProjectRole.VIEWER)
                && hasProjectRole(workspaceId, projectId, principal, ProjectRole.MANAGER);
    }

    public boolean canChangeProjectMemberRole(UUID workspaceId, UUID projectId, UUID targetUserId,
                                               ProjectRole requestedRole, Object principal) {
        if (targetUserId == null || requestedRole == null
                || !projectBelongsToWorkspace(workspaceId, projectId)) {
            return false;
        }

        Optional<ProjectRole> targetRole = projectMembershipRepository
                .findByProject_IdAndUser_Id(projectId, targetUserId)
                .map(ProjectMembership::getRole);
        if (!targetRole.isPresent()) {
            return false;
        }
        if (isWorkspaceAdministrator(workspaceId, principal)) {
            return true;
        }

        return targetRole.get() != ProjectRole.MANAGER
                && canAssignProjectRole(workspaceId, projectId, requestedRole, principal);
    }

    public boolean canRemoveProjectMember(UUID workspaceId, UUID projectId,
                                          UUID targetUserId, Object principal) {
        if (targetUserId == null || !projectBelongsToWorkspace(workspaceId, projectId)) {
            return false;
        }

        Optional<ProjectRole> targetRole = projectMembershipRepository
                .findByProject_IdAndUser_Id(projectId, targetUserId)
                .map(ProjectMembership::getRole);
        if (!targetRole.isPresent()) {
            return false;
        }
        if (isWorkspaceAdministrator(workspaceId, principal)) {
            return true;
        }

        return targetRole.get() != ProjectRole.MANAGER
                && hasProjectRole(workspaceId, projectId, principal, ProjectRole.MANAGER);
    }

    public boolean canReadEvents(UUID workspaceId, UUID projectId, Object principal) {
        if (principal instanceof ApiKeyPrincipal) {
            return false;
        }
        return canReadProject(workspaceId, projectId, principal);
    }

    public boolean canIngestEvents(UUID workspaceId, UUID projectId, Object principal) {
        if (workspaceId == null || projectId == null
                || !projectBelongsToWorkspace(workspaceId, projectId)) {
            return false;
        }

        if (principal instanceof ApiKeyPrincipal apiKeyPrincipal) {
            return apiKeyPrincipal.getWorkspaceId().equals(workspaceId)
                    && apiKeyPrincipal.getProjectId().equals(projectId);
        }

        if (isWorkspaceAdministrator(workspaceId, principal)) {
            return true;
        }

        return currentUserId(principal)
                .filter(userId -> hasWorkspaceMembership(workspaceId, userId))
                .flatMap(userId -> projectMembershipRepository
                        .findByProject_IdAndUser_Id(projectId, userId))
                .map(membership -> membership.getRole() == ProjectRole.MANAGER
                        || membership.getRole() == ProjectRole.CONTRIBUTOR)
                .orElse(false);
    }

    private boolean projectBelongsToWorkspace(UUID workspaceId, UUID projectId) {
        return workspaceId != null && projectId != null
                && projectRepository.findByWorkspace_IdAndId(workspaceId, projectId).isPresent();
    }

    private boolean isWorkspaceAdministrator(UUID workspaceId, Object principal) {
        return currentUserId(principal)
                .flatMap(userId -> workspaceMembershipRepository
                        .findByWorkspace_IdAndUser_Id(workspaceId, userId))
                .map(membership -> membership.getRole() == WorkspaceRole.OWNER
                        || membership.getRole() == WorkspaceRole.ADMIN)
                .orElse(false);
    }

    private boolean hasWorkspaceMembership(UUID workspaceId, UUID userId) {
        return workspaceMembershipRepository.findByWorkspace_IdAndUser_Id(workspaceId, userId).isPresent();
    }

    private boolean hasProjectRole(UUID workspaceId, UUID projectId, Object principal, ProjectRole role) {
        return currentUserId(principal)
                .filter(userId -> hasWorkspaceMembership(workspaceId, userId))
                .flatMap(userId -> projectMembershipRepository
                        .findByProject_IdAndUser_Id(projectId, userId))
                .map(membership -> membership.getRole() == role)
                .orElse(false);
    }

    private Optional<UUID> currentUserId(Object principal) {
        if (!(principal instanceof UserPrincipal userPrincipal) || userPrincipal.userId() == null) {
            return Optional.empty();
        }
        return Optional.of(userPrincipal.userId());
    }
}
