package com.akarengin.pulseforge.workspace.service;

import com.akarengin.pulseforge.common.security.UserPrincipal;
import com.akarengin.pulseforge.workspace.entity.WorkspaceMembership;
import com.akarengin.pulseforge.workspace.entity.WorkspaceRole;
import com.akarengin.pulseforge.workspace.repository.WorkspaceMembershipRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/**
 * Database-backed workspace authorization policy.
 */
@Service("workspaceAuthorizationService")
public class WorkspaceAuthorizationService {

    private final WorkspaceMembershipRepository membershipRepository;
    private final Logger logger = LoggerFactory.getLogger(WorkspaceAuthorizationService.class);

    public WorkspaceAuthorizationService(WorkspaceMembershipRepository membershipRepository) {
        this.membershipRepository = membershipRepository;
    }

    public boolean canReadWorkspace(UUID workspaceId, Object principal) {
        return currentMembership(workspaceId, principal)
                .map(membership -> membership.getRole() == WorkspaceRole.OWNER
                        || membership.getRole() == WorkspaceRole.ADMIN
                        || membership.getRole() == WorkspaceRole.MEMBER)
                .orElse(false);
    }

    public boolean canReadWorkspaceProjects(UUID workspaceId, Object principal) {
        return currentMembership(workspaceId, principal).isPresent();
    }

    public boolean canManageWorkspaceMembers(UUID workspaceId, Object principal) {
        return currentMembership(workspaceId, principal)
                .map(membership -> isWorkspaceAdministrator(membership.getRole()))
                .orElse(false);
    }

    public boolean canGrantWorkspaceRole(UUID workspaceId, WorkspaceRole requestedRole, Object principal) {
        if (requestedRole == null) {
            return false;
        }
        return currentMembership(workspaceId, principal)
                .map(membership -> canGrantRole(membership.getRole(), requestedRole))
                .orElse(false);
    }

    public boolean canChangeWorkspaceRole(UUID workspaceId, UUID targetUserId,
                                         WorkspaceRole requestedRole, Object principal) {
        if (requestedRole == null || targetUserId == null) {
            return false;
        }

        WorkspaceMembership targetMembership = membershipRepository
                .findByWorkspace_IdAndUser_Id(workspaceId, targetUserId)
                .orElse(null);
        if (targetMembership == null || !canGrantWorkspaceRole(workspaceId, requestedRole, principal)) {
            return false;
        }
        return targetMembership.getRole() != WorkspaceRole.OWNER
                || currentMembership(workspaceId, principal)
                        .map(membership -> membership.getRole() == WorkspaceRole.OWNER)
                        .orElse(false);
    }

    public boolean canRemoveWorkspaceMember(UUID workspaceId, UUID targetUserId, Object principal) {
        return canChangeWorkspaceRole(
                workspaceId, targetUserId, WorkspaceRole.MEMBER, principal);
    }

    private Optional<WorkspaceMembership> currentMembership(UUID workspaceId, Object principal) {
        if (!(principal instanceof UserPrincipal userPrincipal)) {
            logger.warn("Unauthorized access attempt to workspace: {}", workspaceId);
            return Optional.empty();
        }
        return membershipRepository.findByWorkspace_IdAndUser_Id(workspaceId, userPrincipal.userId());
    }

    private boolean isWorkspaceAdministrator(WorkspaceRole role) {
        return role == WorkspaceRole.OWNER || role == WorkspaceRole.ADMIN;
    }

    private boolean canGrantRole(WorkspaceRole callerRole, WorkspaceRole requestedRole) {
        return callerRole == WorkspaceRole.OWNER
                || (callerRole == WorkspaceRole.ADMIN && requestedRole != WorkspaceRole.OWNER);
    }
}
