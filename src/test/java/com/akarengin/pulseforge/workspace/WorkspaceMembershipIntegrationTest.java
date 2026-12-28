package com.akarengin.pulseforge.workspace;

import static org.assertj.core.api.Assertions.assertThat;

import com.akarengin.pulseforge.IntegrationTestBase;
import com.akarengin.pulseforge.common.entity.User;
import com.akarengin.pulseforge.user.dto.auth.LoginRequest;
import com.akarengin.pulseforge.user.dto.auth.LoginResponse;
import com.akarengin.pulseforge.user.repository.UserRepository;
import com.akarengin.pulseforge.user.service.UserService;
import com.akarengin.pulseforge.workspace.dto.WorkspaceMembershipResponse;
import com.akarengin.pulseforge.workspace.dto.WorkspaceRoleUpdateRequest;
import com.akarengin.pulseforge.workspace.entity.Workspace;
import com.akarengin.pulseforge.workspace.entity.WorkspaceRole;
import com.akarengin.pulseforge.workspace.repository.WorkspaceMembershipRepository;
import com.akarengin.pulseforge.workspace.repository.WorkspaceRepository;
import com.akarengin.pulseforge.workspace.service.WorkspaceMembershipService;
import com.akarengin.pulseforge.workspace.service.WorkspaceService;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "spring.jpa.open-in-view=false")
class WorkspaceMembershipIntegrationTest extends IntegrationTestBase {

    private static final String PASSWORD = "test-password-123";

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WorkspaceService workspaceService;

    @Autowired
    private WorkspaceRepository workspaceRepository;

    @Autowired
    private WorkspaceMembershipService membershipService;

    @Autowired
    private WorkspaceMembershipRepository membershipRepository;

    private User owner;
    private User member;
    private Workspace workspace;
    private HttpHeaders headers;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString();
        owner = userService.createUser("owner-" + suffix + "@example.com", PASSWORD);
        member = userService.createUser("member-" + suffix + "@example.com", PASSWORD);
        workspace = workspaceService.createWorkspace("workspace-" + suffix, owner.getId());
        membershipService.addUserToWorkspace(workspace.getId(), member.getId(), WorkspaceRole.MEMBER);

        var login = restTemplate.postForEntity(
                "/auth/login", new LoginRequest(owner.getEmail(), PASSWORD), LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody()).isNotNull();
        headers = new HttpHeaders();
        headers.setBearerAuth(login.getBody().token());
    }

    @AfterEach
    void cleanUp() {
        if (workspace != null) {
            membershipRepository.findByWorkspace_Id(workspace.getId())
                    .forEach(membership -> membershipRepository.deleteById(membership.getId()));
            workspaceRepository.deleteById(workspace.getId());
        }
        if (member != null) {
            userRepository.deleteById(member.getId());
        }
        if (owner != null) {
            userRepository.deleteById(owner.getId());
        }
    }

    @Test
    void getMembers_returnsUserEmail() {
        var response = restTemplate.exchange(
                "/api/workspaces/{workspaceId}/members", HttpMethod.GET,
                new HttpEntity<>(headers), WorkspaceMembershipResponse[].class, workspace.getId());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody())
                .extracting(WorkspaceMembershipResponse::userId)
                .containsExactlyInAnyOrder(owner.getId(), member.getId());
        assertThat(response.getBody()).anySatisfy(membership -> {
            assertThat(membership.userId()).isEqualTo(member.getId());
            assertThat(membership.userEmail()).isEqualTo(member.getEmail());
            assertThat(membership.workspaceId()).isEqualTo(workspace.getId());
            assertThat(membership.role()).isEqualTo("MEMBER");
        });
    }

    @Test
    void updateMemberRole_returnsUserEmail() {
        var response = restTemplate.exchange(
                "/api/workspaces/{workspaceId}/members/{userId}", HttpMethod.PUT,
                new HttpEntity<>(new WorkspaceRoleUpdateRequest(WorkspaceRole.ADMIN), headers),
                WorkspaceMembershipResponse.class, workspace.getId(), member.getId());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().userId()).isEqualTo(member.getId());
        assertThat(response.getBody().userEmail()).isEqualTo(member.getEmail());
        assertThat(response.getBody().role()).isEqualTo("ADMIN");
        assertThat(membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), member.getId())
                .orElseThrow().getRole()).isEqualTo(WorkspaceRole.ADMIN);
    }
}
