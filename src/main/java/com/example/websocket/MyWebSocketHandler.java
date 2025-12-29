package com.example.websocket;

import User.UserSession;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class MyWebSocketHandler extends AbstractWebSocketHandler {

    private final Map<String, UserSession> sessions = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper;

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        String request = sessions.get(session.getId()).getUsername() + ": " + message.getPayload();
        log.info("Server received: {}", request);
        sendMessageToAll(request);
    }

    private void sendMessageToAll(String message) {
        for (UserSession userSession : sessions.values()) {
            try {
                userSession.getSession().sendMessage(new TextMessage(message));
            } catch (IOException e) {
                System.err.println("Error sending WebSocket message: " + e.getMessage());
            }
        }
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        String username = null;
        String query = session.getUri().getQuery();
        if (query != null) {
            String[] queryParams = query.split("&");
            for (String param : queryParams) {
                String[] keyValue = param.split("=");
                if ("username".equals(keyValue[0]) && keyValue.length > 1) {
                    username = keyValue[1];
                    break;
                }
            }
        }

        if (username != null) {
            sessions.put(session.getId(), new UserSession(session, username));
            sendMessageToAll("User " + username + " joined");
        } else {
            session.sendMessage(new TextMessage("Error: Username is required."));
            session.close(new CloseStatus(4001, "Username is required"));
        }
    }

    @Override
    public void handleMessage(WebSocketSession session, WebSocketMessage<?> message) {
        String payload = message.getPayload().toString();
        CustomMessage parsedMessage = parseMessage(payload);

        if (parsedMessage != null) {
            switch (parsedMessage.getType()) {
                case "CHAT" -> handleChatMessage(session, parsedMessage);
                case "COMMAND" -> handleCommand(session, parsedMessage);
                // Другие типы сообщений
            }
        }
    }

    private CustomMessage parseMessage(String payload) {
        try {
            return objectMapper.readValue(payload, CustomMessage.class);
        } catch (JsonProcessingException e) {
            log.info("Error parsing JSON message: " + e.getMessage());
            return null;
        }
    }

    private void handleChatMessage(WebSocketSession session, CustomMessage message) {
        String username = sessions.get(session.getId()).getUsername();
        sendMessageToAll(username + ": " + message.getContent());
    }

    private void handleCommand(WebSocketSession session, CustomMessage message) {
        switch (message.getContent()) {
            case "disconnect" -> {
                try {
                    sessions.remove(session.getId());
                    session.close();
                } catch (IOException e) {
                    System.err.println("Error closing WebSocket session: " + e.getMessage());
                }
            }
            case "listUsers" -> {
                String activeUsers = getActiveUsers();
                sendMessage(session, "Active users: " + activeUsers);
            }
        }
    }

    private void sendMessage(WebSocketSession session, String message) {
        try {
            session.sendMessage(new TextMessage(message));
        } catch (IOException e) {
            System.err.println("Error sending WebSocket message: " + e.getMessage());
        }
    }

    private String getActiveUsers() {
        return sessions.values().stream()
                .map(UserSession::getUsername)
                .collect(Collectors.joining(", "));
    }
}
