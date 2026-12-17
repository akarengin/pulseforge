package com.akarengin.pulseforge.workspace.service;

import com.akarengin.pulseforge.workspace.entity.Workspace;
import com.akarengin.pulseforge.workspace.repository.WorkspaceRepository;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMembershipService workspaceMembershipService;

    @Transactional
    public Workspace createWorkspace(@NotBlank String name, UUID ownerUserId) {
        Workspace savedWorkspace = Workspace.builder()
            .name(name)
            .build();
        Workspace createdWorkspace = workspaceRepository.save(savedWorkspace);
        workspaceMembershipService.addInitialOwner(createdWorkspace, ownerUserId);
        return createdWorkspace;
    }

    public Optional<Workspace> getWorkspaceById(UUID id) {
        return workspaceRepository.findById(id);
    }

    public Optional<Workspace> getWorkspaceByName(String name) {
        return workspaceRepository.findByName(name);
    }

}

