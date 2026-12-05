package io.projectpulse.backend.collaboration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.projectpulse.backend.auth.JwtTokenProvider;
import io.projectpulse.backend.collaboration.dto.MessageResponse;
import io.projectpulse.backend.common.UnauthorizedException;
import io.projectpulse.backend.organization.Organization;
import io.projectpulse.backend.project.Project;
import io.projectpulse.backend.project.ProjectRepository;
import io.projectpulse.backend.project.ProjectService;
import io.projectpulse.backend.user.SystemRole;
import io.projectpulse.backend.user.User;
import io.projectpulse.backend.user.UserRepository;
import jakarta.websocket.CloseReason;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class ChatWebSocketTest {

    @Mock private JwtTokenProvider jwtTokenProvider;
    @Mock private UserRepository userRepository;
    @Mock private ProjectRepository projectRepository;
    @Mock private ProjectService projectService;
    @Mock private Session session;
    @Mock private RemoteEndpoint.Async asyncRemote;
    @Mock private EndpointConfig endpointConfig;

    private ChatWebSocketHub hub;
    private ChatWebSocketEndpoint endpoint;

    @BeforeEach
    void setUp() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        hub = new ChatWebSocketHub(mapper);
        endpoint = new ChatWebSocketEndpoint(jwtTokenProvider, userRepository, projectRepository, projectService, hub);
    }

    @Test
    void authorizedUserSubscribesAndReceivesBroadcast() {
        User user = new User("dev@example.com", "hash", "Dev User", SystemRole.MEMBER);
        user.setId(5L);
        Project project = new Project(new Organization(), "Core", "CORE", "Desc", user);
        project.setId(10L);

        when(session.getPathParameters()).thenReturn(Map.of("projectId", "10"));
        when(session.getRequestParameterMap()).thenReturn(Map.of("token", List.of("valid-jwt")));
        when(jwtTokenProvider.validateToken("valid-jwt")).thenReturn(true);
        when(jwtTokenProvider.getUserIdFromJWT("valid-jwt")).thenReturn(5L);
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(projectRepository.findById(10L)).thenReturn(Optional.of(project));
        when(session.getAsyncRemote()).thenReturn(asyncRemote);
        when(session.isOpen()).thenReturn(true);
        when(session.getId()).thenReturn("sess-1");

        endpoint.onOpen(session, endpointConfig);

        assertEquals(1, hub.getActiveConnectionCount(10L));

        MessageResponse msg = new MessageResponse(1L, 10L, 5L, "Dev User", "dev@example.com", "Live WS hello", Instant.now());
        hub.broadcastMessage(10L, msg);

        ArgumentCaptor<String> sentCaptor = ArgumentCaptor.forClass(String.class);
        verify(asyncRemote, atLeast(2)).sendText(sentCaptor.capture());
        assertTrue(sentCaptor.getAllValues().stream().anyMatch(s -> s.contains("CHAT_MESSAGE") && s.contains("Live WS hello")));

        endpoint.onClose(session, new CloseReason(CloseReason.CloseCodes.NORMAL_CLOSURE, "bye"));
        assertEquals(0, hub.getActiveConnectionCount(10L));
    }

    @Test
    void unauthorizedProjectAccessClosesWebSocketWithPolicyViolation() throws Exception {
        User user = new User("other@example.com", "hash", "Other User", SystemRole.MEMBER);
        user.setId(9L);
        Project project = new Project(new Organization(), "Secret", "SEC", "Desc", user);
        project.setId(20L);

        when(session.getPathParameters()).thenReturn(Map.of("projectId", "20"));
        when(session.getRequestParameterMap()).thenReturn(Map.of("token", List.of("valid-jwt")));
        when(jwtTokenProvider.validateToken("valid-jwt")).thenReturn(true);
        when(jwtTokenProvider.getUserIdFromJWT("valid-jwt")).thenReturn(9L);
        when(userRepository.findById(9L)).thenReturn(Optional.of(user));
        when(projectRepository.findById(20L)).thenReturn(Optional.of(project));
        doThrow(new UnauthorizedException("Forbidden")).when(projectService).validateProjectAccess(project, 9L);

        endpoint.onOpen(session, endpointConfig);

        ArgumentCaptor<CloseReason> closeCaptor = ArgumentCaptor.forClass(CloseReason.class);
        verify(session).close(closeCaptor.capture());
        assertEquals(CloseReason.CloseCodes.VIOLATED_POLICY, closeCaptor.getValue().getCloseCode());
        assertEquals(0, hub.getActiveConnectionCount(20L));
    }
}

