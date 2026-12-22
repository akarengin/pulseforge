package com.akarengin.pulseforge.workspace.service;

import com.akarengin.pulseforge.workspace.entity.WorkspaceMembership;
import com.akarengin.pulseforge.workspace.entity.WorkspaceRole;
import com.akarengin.pulseforge.common.entity.User;
import com.akarengin.pulseforge.workspace.entity.Workspace;
import com.akarengin.pulseforge.common.exception.ResourceNotFoundException;
import com.akarengin.pulseforge.workspace.repository.WorkspaceMembershipRepository;
import com.akarengin.pulseforge.user.service.UserService;
import com.akarengin.pulseforge.workspace.repository.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class WorkspaceMembershipService {

    private static final String WORKSPACE_NOT_FOUND_MESSAGE = "Workspace not found for ID ";
    private final WorkspaceMembershipRepository workspaceMembershipRepository;
    private final WorkspaceRepository workspaceRepository;
    private final UserService userService;

    /** Called only by WorkspaceService in the same transaction that creates the workspace. */
    @Transactional
    public WorkspaceMembership addInitialOwner(Workspace workspace, UUID userId) {
        User user = userService.getUserById(userId);
        WorkspaceMembership membership = WorkspaceMembership.builder()
            .workspace(workspace)
            .user(user)
            .role(WorkspaceRole.OWNER)
            .build();
        return workspaceMembershipRepository.save(membership);
    }

    @Transactional
    public WorkspaceMembership addUserToWorkspace(UUID workspaceId, UUID userId, WorkspaceRole role) {
        Workspace workspace = workspaceRepository.findByIdForUpdate(workspaceId)
            .orElseThrow(() -> {
                log.warn("Workspace not found for ID {}", workspaceId);
                return new ResourceNotFoundException(WORKSPACE_NOT_FOUND_MESSAGE + workspaceId);
            });

        User user = userService.getUserById(userId);

        workspaceMembershipRepository.findByWorkspace_IdAndUser_Id(workspaceId, userId)
            .ifPresent(membership -> {
                log.warn("User {} is already a member of workspace {}", userId, workspaceId);
                throw new IllegalStateException("User already member of workspace");
            });

        WorkspaceMembership membership = WorkspaceMembership.builder()
            .workspace(workspace)
            .user(user)
            .role(role)
            .build();

        log.debug("Saving workspace membership {}", membership);
        return workspaceMembershipRepository.save(membership);
    }

    public List<WorkspaceMembership> getWorkspaceMembers(UUID workspaceId) {
        return workspaceMembershipRepository.findByWorkspace_Id(workspaceId);
    }

    public boolean isMember(UUID workspaceId, UUID userId) {
        return workspaceMembershipRepository.findByWorkspace_IdAndUser_Id(workspaceId, userId).isPresent();
    }

    public Optional<WorkspaceRole> getUserRole(UUID workspaceId, UUID userId) {
        return workspaceMembershipRepository.findByWorkspace_IdAndUser_Id(workspaceId, userId)
            .map(WorkspaceMembership::getRole);
    }

    @Transactional
    public WorkspaceMembership updateUserRole(UUID workspaceId, UUID userId, WorkspaceRole newRole) {
        workspaceRepository.findByIdForUpdate(workspaceId)
            .orElseThrow(() -> new ResourceNotFoundException(WORKSPACE_NOT_FOUND_MESSAGE + workspaceId));
        WorkspaceMembership membership = workspaceMembershipRepository
            .findByWorkspace_IdAndUser_Id(workspaceId, userId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "User " + userId + " is not a member of workspace " + workspaceId));

        ensureWorkspaceKeepsAnOwner(workspaceId, membership.getRole(), newRole);
        membership.setRole(newRole);
        WorkspaceMembership updated = workspaceMembershipRepository.save(membership);
        // Initialize lazy user inside the transaction so WorkspaceMembershipMapper can read email safely with open-in-view disabled.
        Hibernate.initialize(updated.getUser());
        return updated;
    }

    @Transactional
    public void removeUserFromWorkspace(UUID workspaceId, UUID userId) {
        workspaceRepository.findByIdForUpdate(workspaceId)
            .orElseThrow(() -> new ResourceNotFoundException(WORKSPACE_NOT_FOUND_MESSAGE + workspaceId));
        WorkspaceMembership membership = workspaceMembershipRepository
            .findByWorkspace_IdAndUser_Id(workspaceId, userId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "User " + userId + " is not a member of workspace " + workspaceId));

        ensureWorkspaceKeepsAnOwner(workspaceId, membership.getRole(), null);
        workspaceMembershipRepository.delete(membership);
    }

    private void ensureWorkspaceKeepsAnOwner(UUID workspaceId, WorkspaceRole currentRole, WorkspaceRole newRole) {
        if (currentRole == WorkspaceRole.OWNER && newRole != WorkspaceRole.OWNER
                && workspaceMembershipRepository.countByWorkspace_IdAndRole(workspaceId, WorkspaceRole.OWNER) <= 1) {
            throw new AccessDeniedException("A workspace must retain at least one OWNER");
        }
    }

}
