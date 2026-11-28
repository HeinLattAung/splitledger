package com.splitledger.group;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.splitledger.common.error.ForbiddenException;
import com.splitledger.common.error.ResourceNotFoundException;
import com.splitledger.group.dto.AddMemberRequest;
import com.splitledger.group.dto.CreateGroupRequest;
import com.splitledger.group.dto.GroupDetailResponse;
import com.splitledger.group.dto.MemberResponse;
import com.splitledger.security.JwtService;
import com.splitledger.security.WebSecurityTestConfig;

@WebMvcTest(GroupController.class)
@Import(WebSecurityTestConfig.class)
class GroupControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private GroupService groupService;

    private final UUID userId = UUID.randomUUID();
    private final UUID groupId = UUID.randomUUID();

    private String bearer() {
        return "Bearer " + jwtService.issueToken(userId, "alice@example.com");
    }

    private GroupDetailResponse sampleGroup() {
        MemberResponse owner = new MemberResponse(userId, "alice@example.com", "Alice", GroupRole.OWNER, Instant.now());
        return new GroupDetailResponse(groupId, "Trip", null, "USD", null, userId, Instant.now(), 0, List.of(owner));
    }

    @Test
    void requestWithoutTokenReturns401Problem() throws Exception {
        mockMvc.perform(get("/api/groups"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
        verifyNoInteractions(groupService);
    }

    @Test
    void requestWithInvalidTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/groups").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.valid-token"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(groupService);
    }

    @Test
    void memberCanReadGroupAndServiceGetsCallerIdFromToken() throws Exception {
        when(groupService.getGroup(userId, groupId)).thenReturn(sampleGroup());

        mockMvc.perform(get("/api/groups/{id}", groupId).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(groupId.toString()))
                .andExpect(jsonPath("$.members[0].role").value("OWNER"));
    }

    @Test
    void nonMemberReadingGroupGets403Problem() throws Exception {
        when(groupService.getGroup(userId, groupId))
                .thenThrow(new ForbiddenException("You are not a member of this group."));

        mockMvc.perform(get("/api/groups/{id}", groupId).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("You are not a member of this group."));
    }

    @Test
    void unknownGroupReturns404Problem() throws Exception {
        when(groupService.getGroup(userId, groupId)).thenThrow(new ResourceNotFoundException("Group not found."));

        mockMvc.perform(get("/api/groups/{id}", groupId).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void createGroupReturns201WithLocation() throws Exception {
        when(groupService.createGroup(eq(userId), any(CreateGroupRequest.class))).thenReturn(sampleGroup());

        mockMvc.perform(post("/api/groups").header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Trip\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/groups/" + groupId))
                .andExpect(jsonPath("$.members[0].role").value("OWNER"));
        verify(groupService).createGroup(eq(userId), any(CreateGroupRequest.class));
    }

    @Test
    void createGroupWithBlankNameReturns400() throws Exception {
        mockMvc.perform(post("/api/groups").header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \",\"currency\":\"dollars\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.currency").exists());
        verifyNoInteractions(groupService);
    }

    @Test
    void nonOwnerAddingMemberGets403() throws Exception {
        when(groupService.addMember(eq(userId), eq(groupId), any(AddMemberRequest.class)))
                .thenThrow(new ForbiddenException("Only a group owner can add members."));

        mockMvc.perform(post("/api/groups/{id}/members", groupId).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"bob@example.com\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Only a group owner can add members."));
    }
}
