package io.projectpulse.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.projectpulse.backend.auth.dto.RegisterRequest;
import io.projectpulse.backend.collaboration.dto.SendMessageRequest;
import io.projectpulse.backend.project.dto.CreateProjectRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class LiveWebSocketAndServerTest {

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("Real Tomcat WebSocket delivers project chat messages in real time and blocks unauthorized tokens")
    void testLiveWebSocketChatBroadcastAndAuth() throws Exception {
        String baseUrl = "http://localhost:" + port;
        RestTemplate rest = new RestTemplate();

        // 1. Register user & create project
        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.setContentType(MediaType.APPLICATION_JSON);

        RegisterRequest regReq = new RegisterRequest("ws.tester@example.com", "Password123!", "WS Tester", "WS Org");
        ResponseEntity<String> regResp = rest.postForEntity(
                baseUrl + "/api/auth/register",
                new HttpEntity<>(objectMapper.writeValueAsString(regReq), jsonHeaders),
                String.class
        );
        assertEquals(HttpStatus.OK, regResp.getStatusCode());
        JsonNode regData = objectMapper.readTree(regResp.getBody()).get("data");
        String token = regData.get("token").asText();
        Long orgId = regData.get("activeOrganizationId").asLong();

        HttpHeaders authHeaders = new HttpHeaders();
        authHeaders.setContentType(MediaType.APPLICATION_JSON);
        authHeaders.setBearerAuth(token);

        CreateProjectRequest projReq = new CreateProjectRequest(orgId, "Live Chat Project", "WSCHAT", "Testing WS");
        ResponseEntity<String> projResp = rest.postForEntity(
                baseUrl + "/api/projects",
                new HttpEntity<>(objectMapper.writeValueAsString(projReq), authHeaders),
                String.class
        );
        Long projectId = objectMapper.readTree(projResp.getBody()).get("data").get("id").asLong();

        // 2. Connect real WebSocket client
        BlockingQueue<String> receivedMessages = new LinkedBlockingQueue<>();
        CompletableFuture<Void> connectedFuture = new CompletableFuture<>();

        HttpClient httpClient = HttpClient.newHttpClient();
        WebSocket ws = httpClient.newWebSocketBuilder()
                .buildAsync(URI.create("ws://localhost:" + port + "/ws/chat/" + projectId + "?token=" + token),
                        new WebSocket.Listener() {
                            private final StringBuilder buffer = new StringBuilder();

                            @Override
                            public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                                buffer.append(data);
                                if (last) {
                                    String full = buffer.toString();
                                    buffer.setLength(0);
                                    if (full.contains("\"CONNECTED\"")) {
                                        connectedFuture.complete(null);
                                    } else {
                                        receivedMessages.offer(full);
                                    }
                                }
                                webSocket.request(1);
                                return null;
                            }
                        })
                .get(5, TimeUnit.SECONDS);

        connectedFuture.get(5, TimeUnit.SECONDS);

        // 3. Send a chat message via REST endpoint -> WebSocket must push it instantaneously
        SendMessageRequest msgReq = new SendMessageRequest("Real-time WebSocket message!");
        rest.postForEntity(
                baseUrl + "/api/projects/" + projectId + "/messages",
                new HttpEntity<>(objectMapper.writeValueAsString(msgReq), authHeaders),
                String.class
        );

        String pushedFrame = receivedMessages.poll(5, TimeUnit.SECONDS);
        assertNotNull(pushedFrame, "Expected real-time WebSocket CHAT_MESSAGE push");
        JsonNode wsPayload = objectMapper.readTree(pushedFrame);
        assertEquals("CHAT_MESSAGE", wsPayload.get("type").asText());
        assertEquals("Real-time WebSocket message!", wsPayload.get("data").get("content").asText());
        assertEquals("WS Tester", wsPayload.get("data").get("userFullName").asText());

        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(3, TimeUnit.SECONDS);

        // 4. Verify unauthorized token gets closed by WebSocket endpoint
        CompletableFuture<Integer> closeCodeFuture = new CompletableFuture<>();
        httpClient.newWebSocketBuilder()
                .buildAsync(URI.create("ws://localhost:" + port + "/ws/chat/" + projectId + "?token=invalid-token"),
                        new WebSocket.Listener() {
                            @Override
                            public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
                                closeCodeFuture.complete(statusCode);
                                return null;
                            }
                        })
                .get(5, TimeUnit.SECONDS);

        Integer closeCode = closeCodeFuture.get(5, TimeUnit.SECONDS);
        assertEquals(1008, closeCode, "Unauthorized WebSocket connection must close with policy violation 1008");
    }
}

