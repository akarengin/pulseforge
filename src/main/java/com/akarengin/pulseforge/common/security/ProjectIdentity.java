package com.akarengin.pulseforge.common.security;

import java.util.UUID;

public record ProjectIdentity(UUID workspaceId, UUID projectId) {}
