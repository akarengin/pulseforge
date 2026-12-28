package com.akarengin.pulseforge.workspace.controller;

import com.akarengin.pulseforge.workspace.dto.WorkspaceRequestDTO;
import com.akarengin.pulseforge.workspace.dto.WorkspaceResponse;
import com.akarengin.pulseforge.workspace.entity.Workspace;
import com.akarengin.pulseforge.workspace.mapper.WorkspaceMapper;
import com.akarengin.pulseforge.workspace.service.WorkspaceService;
import com.akarengin.pulseforge.common.security.UserPrincipal;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/workspaces")
@RequiredArgsConstructor
public class WorkspaceController {

    private final WorkspaceService workspaceService;
    private final WorkspaceMapper workspaceMapper;

    @PostMapping
    @PreAuthorize("isAuthenticated() and principal instanceof T(com.akarengin.pulseforge.common.security.UserPrincipal)")
    public ResponseEntity<WorkspaceResponse> createWorkspace(@RequestBody @Valid WorkspaceRequestDTO request,
                                                            @AuthenticationPrincipal UserPrincipal principal) {
        Workspace workspace = workspaceService.createWorkspace(request.name(), principal.userId());

        URI location = ServletUriComponentsBuilder
            .fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(workspace.getId())
            .toUri();

        return ResponseEntity.created(location).body(workspaceMapper.toResponse(workspace));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@workspaceAuthorizationService.canReadWorkspace(#id, principal)")
    public ResponseEntity<WorkspaceResponse> getWorkspace(@PathVariable UUID id) {
        Optional<Workspace> workspace = workspaceService.getWorkspaceById(id);
        return workspace
            .map(workspaceMapper::toResponse)
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

}

