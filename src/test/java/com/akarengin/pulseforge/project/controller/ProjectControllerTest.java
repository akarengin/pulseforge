package com.akarengin.pulseforge.project.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.akarengin.pulseforge.common.security.ApiKeyValidator;
import com.akarengin.pulseforge.common.security.JwtService;
import com.akarengin.pulseforge.common.security.JwtUserLookup;
import com.akarengin.pulseforge.common.security.SecurityErrorWriter;
import com.akarengin.pulseforge.common.security.UserPrincipal;
import com.akarengin.pulseforge.project.dto.ProjectRequest;
import com.akarengin.pulseforge.project.dto.ProjectResponse;
import com.akarengin.pulseforge.project.entity.Project;
import com.akarengin.pulseforge.project.mapper.ProjectMapper;
import com.akarengin.pulseforge.project.service.ProjectMembershipService;
import com.akarengin.pulseforge.project.service.ProjectService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.junit.jupiter.api.AfterEach;

@WebMvcTest(ProjectController.class)
@ActiveProfiles("test")
@AutoConfigureMockMvc(addFilters = false)
class ProjectControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ProjectService projectService;

    @MockitoBean
    private ProjectMembershipService projectMembershipService;

    @MockitoBean
    private ProjectMapper projectMapper;

    // Security filter dependencies — needed so Spring can instantiate filter @Components
    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private JwtUserLookup jwtUserLookup;

    @MockitoBean
    private ApiKeyValidator apiKeyValidator;

    @MockitoBean
    private SecurityErrorWriter securityErrorWriter;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createProject_returns201() throws Exception {
        UUID workspaceId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        ProjectRequest request = new ProjectRequest("Test Project");
        Project project = Project.builder().id(projectId).name("Test Project").build();
        ProjectResponse response = new ProjectResponse(projectId, workspaceId, "Test Project", Instant.now(), Instant.now());

        when(projectService.createProject(eq(workspaceId), eq("Test Project"))).thenReturn(project);
        when(projectMapper.toResponse(any(Project.class))).thenReturn(response);

        mockMvc.perform(post("/api/workspaces/" + workspaceId + "/projects")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(projectId.toString()))
                .andExpect(jsonPath("$.name").value("Test Project"));
    }

    @Test
    void getProjects_returnsList() throws Exception {
        UUID workspaceId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        Project project = Project.builder().id(projectId).name("P1").build();
        ProjectResponse response = new ProjectResponse(projectId, workspaceId, "P1", Instant.now(), Instant.now());
        UserPrincipal principal = new UserPrincipal(userId, "user@example.com");

        when(projectService.getProjectsVisibleTo(workspaceId, userId)).thenReturn(List.of(project));
        when(projectMapper.toResponseList(List.of(project))).thenReturn(List.of(response));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));

        mockMvc.perform(get("/api/workspaces/" + workspaceId + "/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("P1"));
    }

    @Test
    void deleteProject_returns204() throws Exception {
        UUID workspaceId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();

        doNothing().when(projectService).deleteProject(workspaceId, projectId);

        mockMvc.perform(delete("/api/workspaces/" + workspaceId + "/projects/" + projectId))
                .andExpect(status().isNoContent());
    }
}
