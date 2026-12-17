package com.akarengin.pulseforge.workspace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.akarengin.pulseforge.common.entity.User;
import com.akarengin.pulseforge.common.security.UserPrincipal;
import com.akarengin.pulseforge.workspace.entity.Workspace;
import com.akarengin.pulseforge.workspace.entity.WorkspaceMembership;
import com.akarengin.pulseforge.workspace.entity.WorkspaceRole;
import com.akarengin.pulseforge.workspace.repository.WorkspaceMembershipRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WorkspaceAuthorizationServiceTest {

    @Mock
    private WorkspaceMembershipRepository membershipRepository;

    private WorkspaceAuthorizationService authorizationService;

    private UUID workspaceId;
    private UUID callerId;
    private UUID targetId;
    private UserPrincipal caller;

    @BeforeEach
    void setUp() {
        authorizationService = new WorkspaceAuthorizationService(membershipRepository);
        workspaceId = UUID.randomUUID();
        callerId = UUID.randomUUID();
        targetId = UUID.randomUUID();
        caller = new UserPrincipal(callerId, "caller@example.com");
    }

    @Test
    void ownerCanReadManageAndRemoveMembers() {
        callerMembership(WorkspaceRole.OWNER);
        targetMembership(targetId, WorkspaceRole.MEMBER);

        assertThat(authorizationService.canReadWorkspace(workspaceId, caller)).isTrue();
        assertThat(authorizationService.canManageWorkspaceMembers(workspaceId, caller)).isTrue();
        assertThat(authorizationService.canGrantWorkspaceRole(workspaceId, WorkspaceRole.OWNER, caller)).isTrue();
        assertThat(authorizationService.canRemoveWorkspaceMember(workspaceId, targetId, caller)).isTrue();
    }

    @Test
    void adminCannotGrantOrRemoveOwner() {
        callerMembership(WorkspaceRole.ADMIN);
        targetMembership(targetId, WorkspaceRole.OWNER);

        assertThat(authorizationService.canGrantWorkspaceRole(workspaceId, WorkspaceRole.OWNER, caller)).isFalse();
        assertThat(authorizationService.canChangeWorkspaceRole(
                workspaceId, targetId, WorkspaceRole.ADMIN, caller)).isFalse();
        assertThat(authorizationService.canRemoveWorkspaceMember(workspaceId, targetId, caller)).isFalse();
    }

    @Test
    void adminCanManageNonOwnerRoles() {
        callerMembership(WorkspaceRole.ADMIN);
        targetMembership(targetId, WorkspaceRole.MEMBER);

        assertThat(authorizationService.canGrantWorkspaceRole(workspaceId, WorkspaceRole.MEMBER, caller)).isTrue();
        assertThat(authorizationService.canChangeWorkspaceRole(
                workspaceId, targetId, WorkspaceRole.ADMIN, caller)).isTrue();
        assertThat(authorizationService.canRemoveWorkspaceMember(workspaceId, targetId, caller)).isTrue();
    }

    @Test
    void memberHasReadOnlyWorkspaceAccess() {
        callerMembership(WorkspaceRole.MEMBER);

        assertThat(authorizationService.canReadWorkspace(workspaceId, caller)).isTrue();
        assertThat(authorizationService.canReadWorkspaceProjects(workspaceId, caller)).isTrue();
        assertThat(authorizationService.canManageWorkspaceMembers(workspaceId, caller)).isFalse();
        assertThat(authorizationService.canGrantWorkspaceRole(workspaceId, WorkspaceRole.MEMBER, caller)).isFalse();
    }

    @Test
    void unknownPrincipalFailsClosed() {
        assertThat(authorizationService.canReadWorkspace(workspaceId, new Object())).isFalse();
        assertThat(authorizationService.canManageWorkspaceMembers(workspaceId, new Object())).isFalse();
    }

    private void callerMembership(WorkspaceRole role) {
        WorkspaceMembership membership = workspaceMembership(callerId, role);
        when(membershipRepository.findByWorkspace_IdAndUser_Id(workspaceId, callerId))
                .thenReturn(Optional.of(membership));
    }

    private void targetMembership(UUID userId, WorkspaceRole role) {
        when(membershipRepository.findByWorkspace_IdAndUser_Id(workspaceId, userId))
                .thenReturn(Optional.of(workspaceMembership(userId, role)));
    }

    private WorkspaceMembership workspaceMembership(UUID userId, WorkspaceRole role) {
        Workspace workspace = Workspace.builder().id(workspaceId).name("Workspace").build();
        User user = User.builder().id(userId).email("target@example.com").build();
        return WorkspaceMembership.builder()
                .workspace(workspace)
                .user(user)
                .role(role)
                .build();
    }
}
