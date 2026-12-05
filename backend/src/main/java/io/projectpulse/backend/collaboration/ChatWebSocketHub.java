package io.projectpulse.backend.collaboration;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.projectpulse.backend.collaboration.dto.MessageResponse;
import jakarta.websocket.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class ChatWebSocketHub {

    private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketHub.class);

    private final ConcurrentHashMap<Long, Set<Session>> projectSessions = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper;

    public ChatWebSocketHub(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void register(Long projectId, Session session) {
        projectSessions.computeIfAbsent(projectId, k -> ConcurrentHashMap.newKeySet()).add(session);
        logger.debug("WebSocket session {} subscribed to project {}", session.getId(), projectId);
    }

    public void unregister(Long projectId, Session session) {
        if (projectId == null || session == null) return;
        Set<Session> sessions = projectSessions.get(projectId);
        if (sessions != null) {
            sessions.remove(session);
            if (sessions.isEmpty()) {
                projectSessions.remove(projectId, sessions);
            }
        }
    }

    public void broadcastMessage(Long projectId, MessageResponse message) {
        Set<Session> sessions = projectSessions.get(projectId);
        if (sessions == null || sessions.isEmpty()) return;

        try {
            String json = objectMapper.writeValueAsString(Map.of(
                    "type", "CHAT_MESSAGE",
                    "data", message
            ));
            for (Session session : sessions) {
                if (session.isOpen()) {
                    session.getAsyncRemote().sendText(json);
                } else {
                    sessions.remove(session);
                }
            }
        } catch (Exception ex) {
            logger.warn("Failed to broadcast WebSocket chat message for project {}: {}", projectId, ex.getMessage());
        }
    }

    public int getActiveConnectionCount(Long projectId) {
        Set<Session> sessions = projectSessions.get(projectId);
        return sessions != null ? sessions.size() : 0;
    }
}

