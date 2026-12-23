package com.javenture.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.javenture.protocol.PacketCodec;
import com.javenture.world.GameWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class TwoPlayerSyncIntegrationTest {

    private GameServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.shutdown();
        }
    }

    @Test
    void twoWebSocketPlayersSyncCoordinatesInRealTime() throws Exception {
        server = new GameServer(0);
        server.startAsync();
        URI uri = URI.create("ws://localhost:" + server.getBoundPort() + GameServer.WS_PATH);

        HttpClient client = HttpClient.newHttpClient();

        CompletableFuture<String> p1Welcome = new CompletableFuture<>();
        CompletableFuture<String> p2Welcome = new CompletableFuture<>();
        CompletableFuture<JsonNode> p2SawP1Move = new CompletableFuture<>();

        WebSocket ws1 = connectClient(client, uri, p1Welcome, new AtomicReference<>());
        WebSocket ws2 = connectClient(client, uri, p2Welcome, new AtomicReference<>(p2SawP1Move));

        ws1.sendText("""
                {"type":"C2S_AUTH","seq":1,"ts":1000,"payload":{"username":"player1","token":"dev","classId":"Bladeborn"}}
                """, true).join();
        ws2.sendText("""
                {"type":"C2S_AUTH","seq":1,"ts":1000,"payload":{"username":"player2","token":"dev","classId":"Arcanist"}}
                """, true).join();

        JsonNode welcome1 = PacketCodec.decode(p1Welcome.get(5, TimeUnit.SECONDS));
        JsonNode welcome2 = PacketCodec.decode(p2Welcome.get(5, TimeUnit.SECONDS));
        assertEquals("S2C_WELCOME", welcome1.path("type").asText());
        assertEquals("S2C_WELCOME", welcome2.path("type").asText());

        // Player 1 moves right; Player 2 should observe Player 1's x > SPAWN_X in S2C_WORLD_STATE
        ws1.sendText("""
                {"type":"C2S_MOVE","seq":2,"ts":1050,"payload":{"dx":1.0,"dy":0.0,"facing":"right","sprint":false}}
                """, true).join();

        JsonNode worldState = p2SawP1Move.get(5, TimeUnit.SECONDS);
        assertEquals("S2C_WORLD_STATE", worldState.path("type").asText());

        JsonNode p1Node = null;
        for (JsonNode p : worldState.path("payload").path("players")) {
            if ("player1".equals(p.path("name").asText())) {
                p1Node = p;
                break;
            }
        }
        assertNotNull(p1Node, "Player 2 should receive Player 1 in S2C_WORLD_STATE");
        assertTrue(p1Node.path("x").asDouble() > GameWorld.SPAWN_X,
                "Player 1 X coordinate should advance beyond spawn");

        ws1.sendClose(WebSocket.NORMAL_CLOSURE, "done").join();
        ws2.sendClose(WebSocket.NORMAL_CLOSURE, "done").join();
    }

    private WebSocket connectClient(
            HttpClient client,
            URI uri,
            CompletableFuture<String> welcomeFuture,
            AtomicReference<CompletableFuture<JsonNode>> movedWorldStateFutureRef) {
        StringBuilder buffer = new StringBuilder();
        return client.newWebSocketBuilder().buildAsync(uri, new WebSocket.Listener() {
            @Override
            public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                buffer.append(data);
                if (last) {
                    String msg = buffer.toString();
                    buffer.setLength(0);
                    try {
                        JsonNode node = PacketCodec.decode(msg);
                        String type = node.path("type").asText();
                        if ("S2C_WELCOME".equals(type)) {
                            welcomeFuture.complete(msg);
                        } else if ("S2C_WORLD_STATE".equals(type) && movedWorldStateFutureRef.get() != null) {
                            for (JsonNode p : node.path("payload").path("players")) {
                                if ("player1".equals(p.path("name").asText())
                                        && p.path("x").asDouble() > GameWorld.SPAWN_X + 1.0) {
                                    movedWorldStateFutureRef.get().complete(node);
                                    break;
                                }
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }
                webSocket.request(1);
                return null;
            }
        }).join();
    }
}
