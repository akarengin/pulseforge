package com.akarengin.pulseforge.workspace.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.akarengin.pulseforge.common.exception.ResourceNotFoundException;
import com.akarengin.pulseforge.common.security.ApiKeyValidator;
import com.akarengin.pulseforge.common.security.ProjectIdentity;
import com.akarengin.pulseforge.project.entity.Project;
import com.akarengin.pulseforge.project.repository.ProjectRepository;
import com.akarengin.pulseforge.workspace.entity.ApiKey;
import com.akarengin.pulseforge.workspace.repository.ApiKeyRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ApiKeyService implements ApiKeyValidator {
    private final ApiKeyRepository apiKeyRepository;
    private final ProjectRepository projectRepository;

    public String generateApiKey(UUID workspaceId, UUID projectId) {
        Project project = projectRepository.findByWorkspace_IdAndId(workspaceId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Project " + projectId + " does not belong to workspace " + workspaceId));
        String key = UUID.randomUUID().toString();
        String hashKey = hashKey(key);
        apiKeyRepository.save(ApiKey.builder().project(project).keyHash(hashKey).build());
        return key;
    }

    @Transactional
    public void revokeApiKey(UUID workspaceId, UUID projectId, UUID keyId) {
        projectRepository.findByWorkspace_IdAndId(workspaceId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Project " + projectId + " does not belong to workspace " + workspaceId));
        ApiKey apiKey = apiKeyRepository.findByIdAndProject_Id(keyId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "API key " + keyId + " does not belong to project " + projectId));
        apiKeyRepository.delete(apiKey);
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectIdentity validateApiKey(String plainKey) {
        String hashKey = hashKey(plainKey);
        Optional<ApiKey> apiKey = apiKeyRepository.findByKeyHash(hashKey);
        if (apiKey.isPresent()) {
            Project project = apiKey.get().getProject();
            return new ProjectIdentity(project.getWorkspace().getId(), project.getId());
        }
        return null;
    }

    private String hashKey(String plainKey) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(plainKey.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }
}
