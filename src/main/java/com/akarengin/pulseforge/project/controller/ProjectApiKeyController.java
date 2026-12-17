package com.akarengin.pulseforge.project.controller;

import com.akarengin.pulseforge.workspace.service.ApiKeyService;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/projects/{projectId}/api-keys")
@RequiredArgsConstructor
public class ProjectApiKeyController {

    private final ApiKeyService apiKeyService;

    @PostMapping
    @PreAuthorize("@workspaceAuthorizationService.canManageWorkspaceMembers(#workspaceId, principal)")
    public ResponseEntity<Map<String, String>> issueApiKey(
            @PathVariable UUID workspaceId,
            @PathVariable UUID projectId) {
        String secret = apiKeyService.generateApiKey(workspaceId, projectId);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "apiKey", secret,
                "warning", "Save this key - it won't be shown again"
        ));
    }

    @DeleteMapping("/{keyId}")
    @PreAuthorize("@workspaceAuthorizationService.canManageWorkspaceMembers(#workspaceId, principal)")
    public ResponseEntity<Void> revokeApiKey(
            @PathVariable UUID workspaceId,
            @PathVariable UUID projectId,
            @PathVariable UUID keyId) {
        apiKeyService.revokeApiKey(workspaceId, projectId, keyId);
        return ResponseEntity.noContent().build();
    }
}
