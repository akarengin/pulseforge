package com.akarengin.pulseforge.workspace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.akarengin.pulseforge.workspace.entity.Workspace;
import com.akarengin.pulseforge.workspace.entity.WorkspaceMembership;
import com.akarengin.pulseforge.workspace.entity.WorkspaceRole;
import com.akarengin.pulseforge.workspace.repository.WorkspaceRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WorkspaceServiceTest {

    @Mock
    private WorkspaceRepository workspaceRepository;

    @Mock
    private WorkspaceMembershipService workspaceMembershipService;

    @InjectMocks
    private WorkspaceService workspaceService;

    @Captor
    private ArgumentCaptor<Workspace> workspaceCaptor;

    @Test
    void createWorkspace_buildsAndSavesWorkspace() {
        when(workspaceRepository.findByName("acme")).thenReturn(Optional.empty());
        when(workspaceRepository.save(any(Workspace.class))).thenAnswer(invocation -> invocation.getArgument(0));
        UUID ownerUserId = UUID.randomUUID();
        WorkspaceMembership ownerMembership = WorkspaceMembership.builder().role(WorkspaceRole.OWNER).build();
        when(workspaceMembershipService.addInitialOwner(any(Workspace.class), eq(ownerUserId)))
                .thenReturn(ownerMembership);

        Workspace result = workspaceService.createWorkspace("acme", ownerUserId);

        verify(workspaceRepository).findByName("acme");
        verify(workspaceRepository).save(workspaceCaptor.capture());
        Workspace saved = workspaceCaptor.getValue();

        assertThat(saved.getName()).isEqualTo("acme");
        assertThat(result).isEqualTo(saved);
    }

    @Test
    void createWorkspace_shouldThrowException_whenNameAlreadyExists() {
        Workspace existing = Workspace.builder().id(UUID.randomUUID()).name("acme").build();
        UUID ownerUserId = UUID.randomUUID();
        when(workspaceRepository.findByName("acme")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> workspaceService.createWorkspace("acme", ownerUserId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("acme");

        verify(workspaceRepository, never()).save(any(Workspace.class));
        verify(workspaceMembershipService, never()).addInitialOwner(any(Workspace.class), any(UUID.class));
    }

    @Test
    void getWorkspaceById_delegatesToRepository() {
        var workspaceId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        var workspace = Workspace.builder().id(workspaceId).name("acme").build();
        when(workspaceRepository.findById(workspaceId)).thenReturn(Optional.of(workspace));

        Optional<Workspace> result = workspaceService.getWorkspaceById(workspaceId);

        assertThat(result).contains(workspace);
    }

    @Test
    void getWorkspaceByName_delegatesToRepository() {
        var workspaceId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        var workspace = Workspace.builder().id(workspaceId).name("acme").build();
        when(workspaceRepository.findByName("acme")).thenReturn(Optional.of(workspace));

        Optional<Workspace> result = workspaceService.getWorkspaceByName("acme");

        assertThat(result).contains(workspace);
    }
}
