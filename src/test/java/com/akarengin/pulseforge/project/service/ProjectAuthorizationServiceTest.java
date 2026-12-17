package com.akarengin.pulseforge.project.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.akarengin.pulseforge.common.security.ProjectIdentity;
import com.akarengin.pulseforge.common.security.ApiKeyPrincipal;
import com.akarengin.pulseforge.common.security.UserPrincipal;
import com.akarengin.pulseforge.project.entity.Project;
import com.akarengin.pulseforge.project.entity.ProjectMembership;
import com.akarengin.pulseforge.project.entity.ProjectRole;
import com.akarengin.pulseforge.project.repository.ProjectMembershipRepository;
import com.akarengin.pulseforge.project.repository.ProjectRepository;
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
class ProjectAuthorizationServiceTest {

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private ProjectMembershipRepository projectMembershipRepository;

    @Mock
    private WorkspaceMembershipRepository workspaceMembershipRepository;

    private ProjectAuthorizationService authorizationService;

    private UUID workspaceId;
    private UUID projectId;
    private UUID userId;
    private UserPrincipal principal;

    @BeforeEach
    void setUp() {
        authorizationService = new ProjectAuthorizationService(
                projectRepository, projectMembershipRepository, workspaceMembershipRepository);
        workspaceId = UUID.randomUUID();
        projectId = UUID.randomUUID();
        userId = UUID.randomUUID();
        principal = new UserPrincipal(userId, "user@example.com");
        Project project = Project.builder().id(projectId).build();
        when(projectRepository.findByWorkspace_IdAndId(workspaceId, projectId))
                .thenReturn(Optional.of(project));
    }

    @Test
    void workspaceOwnerCanIngestAndReadEvents() {
        workspaceRole(WorkspaceRole.OWNER);

        assertThat(authorizationService.canIngestEvents(workspaceId, projectId, principal)).isTrue();
        assertThat(authorizationService.canReadEvents(workspaceId, projectId, principal)).isTrue();
    }

    @Test
    void workspaceAdminCanIngestAndReadEvents() {
        workspaceRole(WorkspaceRole.ADMIN);

        assertThat(authorizationService.canIngestEvents(workspaceId, projectId, principal)).isTrue();
        assertThat(authorizationService.canReadEvents(workspaceId, projectId, principal)).isTrue();
    }

    @Test
    void projectManagerAndContributorCanIngest() {
        workspaceRole(WorkspaceRole.MEMBER);

        for (ProjectRole role : new ProjectRole[]{ProjectRole.MANAGER, ProjectRole.CONTRIBUTOR}) {
            projectRole(role);
            assertThat(authorizationService.canIngestEvents(workspaceId, projectId, principal)).isTrue();
        }
    }

    @Test
    void projectViewerCanReadButNotIngest() {
        workspaceRole(WorkspaceRole.MEMBER);
        projectRole(ProjectRole.VIEWER);

        assertThat(authorizationService.canReadEvents(workspaceId, projectId, principal)).isTrue();
        assertThat(authorizationService.canIngestEvents(workspaceId, projectId, principal)).isFalse();
    }

    @Test
    void staleProjectMembershipCannotBypassRemovedWorkspaceMembership() {
        when(workspaceMembershipRepository.findByWorkspace_IdAndUser_Id(workspaceId, userId))
                .thenReturn(Optional.empty());

        assertThat(authorizationService.canIngestEvents(workspaceId, projectId, principal)).isFalse();
        assertThat(authorizationService.canReadEvents(workspaceId, projectId, principal)).isFalse();
    }

    @Test
    void projectApiKeyCanOnlyIngestItsExactProject() {
        ApiKeyPrincipal exactKey = new ApiKeyPrincipal(new ProjectIdentity(workspaceId, projectId));
        ApiKeyPrincipal wrongProject = new ApiKeyPrincipal(
                new ProjectIdentity(workspaceId, UUID.randomUUID()));

        assertThat(authorizationService.canIngestEvents(workspaceId, projectId, exactKey)).isTrue();
        assertThat(authorizationService.canIngestEvents(workspaceId, projectId, wrongProject)).isFalse();
        assertThat(authorizationService.canReadProject(workspaceId, projectId, exactKey)).isFalse();
        assertThat(authorizationService.canReadEvents(workspaceId, projectId, exactKey)).isFalse();
    }

    @Test
    void mismatchedWorkspaceProjectPairIsDenied() {
        ApiKeyPrincipal key = new ApiKeyPrincipal(
                new ProjectIdentity(UUID.randomUUID(), projectId));

        assertThat(authorizationService.canIngestEvents(workspaceId, projectId, key)).isFalse();
    }

    @Test
    void workspaceMemberCannotManageOrSelfAssignProjectMembership() {
        workspaceRole(WorkspaceRole.MEMBER);
        projectRole(ProjectRole.VIEWER);

        assertThat(authorizationService.canManageProjectMembers(workspaceId, projectId, principal)).isFalse();
        assertThat(authorizationService.canAssignProjectRole(
                workspaceId, projectId, ProjectRole.MANAGER, principal)).isFalse();
    }

    @Test
    void projectManagerCanManageMembershipButCannotGrantManagerRole() {
        workspaceRole(WorkspaceRole.MEMBER);
        projectRole(ProjectRole.MANAGER);

        assertThat(authorizationService.canManageProjectMembers(workspaceId, projectId, principal)).isTrue();
        assertThat(authorizationService.canAssignProjectRole(
                workspaceId, projectId, ProjectRole.CONTRIBUTOR, principal)).isTrue();
        assertThat(authorizationService.canAssignProjectRole(
                workspaceId, projectId, ProjectRole.MANAGER, principal)).isFalse();
    }

    private void workspaceRole(WorkspaceRole role) {
        WorkspaceMembership membership = WorkspaceMembership.builder().role(role).build();
        when(workspaceMembershipRepository.findByWorkspace_IdAndUser_Id(workspaceId, userId))
                .thenReturn(Optional.of(membership));
    }

    private void projectRole(ProjectRole role) {
        ProjectMembership membership = ProjectMembership.builder().role(role).build();
        when(projectMembershipRepository.findByProject_IdAndUser_Id(projectId, userId))
                .thenReturn(Optional.of(membership));
    }
}
