package io.projectpulse.backend.collaboration;

import io.projectpulse.backend.auth.JwtTokenProvider;
import io.projectpulse.backend.project.ProjectRepository;
import io.projectpulse.backend.project.ProjectService;
import io.projectpulse.backend.user.UserRepository;
import jakarta.servlet.ServletContext;
import jakarta.websocket.server.ServerContainer;
import jakarta.websocket.server.ServerEndpointConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class WebSocketRegistrationConfig {

    private static final Logger logger = LoggerFactory.getLogger(WebSocketRegistrationConfig.class);

    private final ServletContext servletContext;
    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final ProjectService projectService;
    private final ChatWebSocketHub chatWebSocketHub;

    public WebSocketRegistrationConfig(ServletContext servletContext,
                                       JwtTokenProvider jwtTokenProvider,
                                       UserRepository userRepository,
                                       ProjectRepository projectRepository,
                                       ProjectService projectService,
                                       ChatWebSocketHub chatWebSocketHub) {
        this.servletContext = servletContext;
        this.jwtTokenProvider = jwtTokenProvider;
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.projectService = projectService;
        this.chatWebSocketHub = chatWebSocketHub;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void registerWebSocketEndpoints() {
        Object attr = servletContext.getAttribute("jakarta.websocket.server.ServerContainer");
        if (!(attr instanceof ServerContainer serverContainer)) {
            logger.debug("No Jakarta WebSocket ServerContainer available (likely MockMvc test context); skipping WS registration.");
            return;
        }

        try {
            ServerEndpointConfig config = ServerEndpointConfig.Builder
                    .create(ChatWebSocketEndpoint.class, "/ws/chat/{projectId}")
                    .configurator(new ServerEndpointConfig.Configurator() {
                        @Override
                        @SuppressWarnings("unchecked")
                        public <T> T getEndpointInstance(Class<T> endpointClass) {
                            return (T) new ChatWebSocketEndpoint(
                                    jwtTokenProvider,
                                    userRepository,
                                    projectRepository,
                                    projectService,
                                    chatWebSocketHub
                            );
                        }
                    })
                    .build();

            serverContainer.addEndpoint(config);
            logger.info("Registered real-time WebSocket chat endpoint at /ws/chat/{{projectId}}");
        } catch (Exception ex) {
            logger.warn("WebSocket endpoint registration notice: {}", ex.getMessage());
        }
    }
}

