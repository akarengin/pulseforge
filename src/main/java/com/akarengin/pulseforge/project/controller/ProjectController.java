package com.akarengin.pulseforge.project.controller;

import com.akarengin.pulseforge.project.dto.ProjectRequest;
import com.akarengin.pulseforge.project.dto.ProjectResponse;
import com.akarengin.pulseforge.project.entity.Project;
import com.akarengin.pulseforge.project.mapper.ProjectMapper;
import com.akarengin.pulseforge.project.service.ProjectService;
import com.akarengin.pulseforge.common.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/projects")
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectService projectService;
    private final ProjectMapper projectMapper;

    @PostMapping
    @PreAuthorize("@projectAuthorizationService.canCreateProject(#workspaceId, principal)")
    public ResponseEntity<ProjectResponse> createProject(@PathVariable UUID workspaceId,
                                                       @Valid @RequestBody ProjectRequest request) {
        Project project = projectService.createProject(workspaceId, request.getName());
        URI location = ServletUriComponentsBuilder
                .fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(project.getId())
                .toUri();
        return ResponseEntity.created(location).body(projectMapper.toResponse(project));
    }

    @GetMapping
    @PreAuthorize("@workspaceAuthorizationService.canReadWorkspaceProjects(#workspaceId, principal)")
    public ResponseEntity<List<ProjectResponse>> getProjects(@PathVariable UUID workspaceId,
                                                              @AuthenticationPrincipal UserPrincipal principal) {
        List<Project> projects = projectService.getProjectsVisibleTo(workspaceId, principal.userId());
        return ResponseEntity.ok(projectMapper.toResponseList(projects));
    }

    @GetMapping("/{projectId}")
    @PreAuthorize("@projectAuthorizationService.canReadProject(#workspaceId, #projectId, principal)")
    public ResponseEntity<ProjectResponse> getProject(@PathVariable UUID workspaceId,
                                                      @PathVariable UUID projectId) {
        Project project = projectService.getProject(workspaceId, projectId);
        return ResponseEntity.ok(projectMapper.toResponse(project));
    }

    @DeleteMapping("/{projectId}")
    @PreAuthorize("@projectAuthorizationService.canDeleteProject(#workspaceId, #projectId, principal)")
    public ResponseEntity<Void> deleteProject(@PathVariable UUID workspaceId,
                                            @PathVariable UUID projectId) {
        projectService.deleteProject(workspaceId, projectId);
        return ResponseEntity.noContent().build();
    }
}
