package com.akarengin.pulseforge.user.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.akarengin.pulseforge.user.dto.UserRequest;
import com.akarengin.pulseforge.common.entity.User;
import com.akarengin.pulseforge.common.security.ApiKeyValidator;
import com.akarengin.pulseforge.common.security.JwtService;
import com.akarengin.pulseforge.common.security.JwtUserLookup;
import com.akarengin.pulseforge.common.security.SecurityErrorWriter;
import com.akarengin.pulseforge.user.mapper.UserMapper;
import com.akarengin.pulseforge.user.dto.UserResponse;
import com.akarengin.pulseforge.user.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(UserController.class)
@ActiveProfiles("test")
@AutoConfigureMockMvc(addFilters = false)
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private UserMapper userMapper;

    @MockitoBean
    private JwtUserLookup jwtUserLookup;

    // Security filter dependencies
    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyValidator apiKeyValidator;

    @MockitoBean
    private SecurityErrorWriter securityErrorWriter;

    @Test
    void createUser_shouldReturn201() throws Exception {
        UserRequest request = new UserRequest("test@example.com", "password123");
        UUID userId = UUID.randomUUID();
        User user = User.builder()
                .id(userId)
                .email(request.email())
                .passwordHash("hashedPassword")
                .build();

        when(userService.createUser(anyString(), anyString())).thenReturn(user);
        when(userMapper.toResponse(user)).thenReturn(new UserResponse(userId, request.email(), null));

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.id").value(userId.toString()))
                .andExpect(jsonPath("$.email").value(request.email()));
    }
}
