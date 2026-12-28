package com.akarengin.pulseforge.common.security;

public interface ApiKeyValidator {
    ProjectIdentity validateApiKey(String plainKey);
}
