package com.akarengin.pulseforge.workspace.service;

import com.akarengin.pulseforge.workspace.entity.Workspace;
import com.akarengin.pulseforge.workspace.repository.WorkspaceRepository;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMembershipService workspaceMembershipService;

    @Transactional
    public Workspace createWorkspace(@NotBlank String name, UUID ownerUserId) {
        workspaceRepository.findByName(name)
            .ifPresent(existing -> {
                log.warn("Workspace with name '{}' already exists", name);
                throw new IllegalStateException("Workspace with name '" + name + "' already exists");
            });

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

