package io.projectpulse.backend.collaboration;

import io.projectpulse.backend.auth.JwtTokenProvider;
import io.projectpulse.backend.project.Project;
import io.projectpulse.backend.project.ProjectRepository;
import io.projectpulse.backend.project.ProjectService;
import io.projectpulse.backend.user.User;
import io.projectpulse.backend.user.UserRepository;
import io.projectpulse.backend.user.UserStatus;
import jakarta.websocket.CloseReason;
import jakarta.websocket.Endpoint;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.MessageHandler;
import jakarta.websocket.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.List;

public class ChatWebSocketEndpoint extends Endpoint {

    private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketEndpoint.class);

    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final ProjectService projectService;
    private final ChatWebSocketHub hub;

    private Long subscribedProjectId;

    public ChatWebSocketEndpoint(JwtTokenProvider jwtTokenProvider,
                                 UserRepository userRepository,
                                 ProjectRepository projectRepository,
                                 ProjectService projectService,
                                 ChatWebSocketHub hub) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.projectService = projectService;
        this.hub = hub;
    }

    @Override
    public void onOpen(Session session, EndpointConfig config) {
        try {
            String projParam = session.getPathParameters().get("projectId");
            Long projectId = Long.parseLong(projParam);

            List<String> tokenParams = session.getRequestParameterMap().get("token");
            String token = (tokenParams != null && !tokenParams.isEmpty()) ? tokenParams.get(0) : null;

            if (token == null || !jwtTokenProvider.validateToken(token)) {
                closeUnauthorized(session, "Invalid or missing JWT token");
                return;
            }

            Long userId = jwtTokenProvider.getUserIdFromJWT(token);
            User user = userRepository.findById(userId).orElse(null);
            if (user == null || user.getStatus() != UserStatus.ACTIVE) {
                closeUnauthorized(session, "Account inactive or suspended");
                return;
            }

            Project project = projectRepository.findById(projectId).orElse(null);
            if (project == null) {
                closeUnauthorized(session, "Project not found");
                return;
            }

            projectService.validateProjectAccess(project, userId);

            this.subscribedProjectId = projectId;
            hub.register(projectId, session);

            session.addMessageHandler(new MessageHandler.Whole<String>() {
                @Override
                public void onMessage(String message) {
                    if ("PING".equalsIgnoreCase(message.trim())) {
                        session.getAsyncRemote().sendText("{\"type\":\"PONG\"}");
                    }
                }
            });

            session.getAsyncRemote().sendText("{\"type\":\"CONNECTED\",\"projectId\":" + projectId + "}");
        } catch (Exception ex) {
            logger.debug("WebSocket chat authorization rejected: {}", ex.getMessage());
            closeUnauthorized(session, "Unauthorized");
        }
    }

    @Override
    public void onClose(Session session, CloseReason closeReason) {
        hub.unregister(subscribedProjectId, session);
    }

    @Override
    public void onError(Session session, Throwable thr) {
        hub.unregister(subscribedProjectId, session);
    }

    private void closeUnauthorized(Session session, String reason) {
        try {
            session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, reason));
        } catch (IOException ignored) {}
    }
}

