package com.akarengin.pulseforge.workspace.controller;

import com.akarengin.pulseforge.workspace.dto.WorkspaceMembershipRequest;
import com.akarengin.pulseforge.workspace.dto.WorkspaceMembershipResponse;
import com.akarengin.pulseforge.workspace.dto.WorkspaceRoleUpdateRequest;
import com.akarengin.pulseforge.workspace.entity.WorkspaceMembership;
import com.akarengin.pulseforge.workspace.mapper.WorkspaceMembershipMapper;
import com.akarengin.pulseforge.workspace.service.WorkspaceMembershipService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/members")
@RequiredArgsConstructor
public class WorkspaceMembershipController {

    private final WorkspaceMembershipService workspaceMembershipService;
    private final WorkspaceMembershipMapper workspaceMembershipMapper;

    @PostMapping
    @PreAuthorize("@workspaceAuthorizationService.canManageWorkspaceMembers(#workspaceId, principal)"
            + " and @workspaceAuthorizationService.canGrantWorkspaceRole(#workspaceId, #request.role(), principal)")
    public ResponseEntity<WorkspaceMembershipResponse> addMember(
            @PathVariable UUID workspaceId,
            @Valid @RequestBody WorkspaceMembershipRequest request) {

        WorkspaceMembership membership = workspaceMembershipService.addUserToWorkspace(
                workspaceId, request.userId(), request.role()
        );

        URI location = ServletUriComponentsBuilder
                .fromCurrentRequest()
                .path("/{userId}")
                .buildAndExpand(membership.getUser().getId())
                .toUri();

        return ResponseEntity.created(location).body(workspaceMembershipMapper.toResponse(membership));
    }

    @GetMapping
    @PreAuthorize("@workspaceAuthorizationService.canManageWorkspaceMembers(#workspaceId, principal)")
    public ResponseEntity<List<WorkspaceMembershipResponse>> getMembers(@PathVariable UUID workspaceId) {
        List<WorkspaceMembership> members = workspaceMembershipService.getWorkspaceMembers(workspaceId);
        return ResponseEntity.ok(workspaceMembershipMapper.toResponseList(members));
    }

    @PutMapping("/{userId}")
    @PreAuthorize("@workspaceAuthorizationService.canManageWorkspaceMembers(#workspaceId, principal)"
            + " and @workspaceAuthorizationService.canChangeWorkspaceRole(#workspaceId, #userId, #request.role(), principal)")
    public ResponseEntity<WorkspaceMembershipResponse> updateMemberRole(
            @PathVariable UUID workspaceId,
            @PathVariable UUID userId,
            @Valid @RequestBody WorkspaceRoleUpdateRequest request) {
        WorkspaceMembership membership = workspaceMembershipService.updateUserRole(
                workspaceId, userId, request.role());
        return ResponseEntity.ok(workspaceMembershipMapper.toResponse(membership));
    }

    @DeleteMapping("/{userId}")
    @PreAuthorize("@workspaceAuthorizationService.canRemoveWorkspaceMember(#workspaceId, #userId, principal)")
    public ResponseEntity<Void> removeMember(@PathVariable UUID workspaceId, @PathVariable UUID userId) {
        workspaceMembershipService.removeUserFromWorkspace(workspaceId, userId);
        return ResponseEntity.noContent().build();
    }
}
