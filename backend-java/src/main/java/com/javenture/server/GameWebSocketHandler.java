package com.javenture.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.javenture.ai.NpcBrainService;
import com.javenture.model.PlayerState;
import com.javenture.protocol.PacketCodec;
import com.javenture.world.GameWorld;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;

import java.util.concurrent.ExecutorService;

/**
 * Netty WebSocket handler that offloads auth/async work to Java 21 Virtual Threads
 * and routes real-time movement packets to GameWorld without blocking the EventLoop.
 */
public class GameWebSocketHandler extends SimpleChannelInboundHandler<TextWebSocketFrame> {

    private final GameWorld world;
    private final ExecutorService virtualExecutor;
    private final NpcBrainService npcBrainService;

    public GameWebSocketHandler(GameWorld world, ExecutorService virtualExecutor, NpcBrainService npcBrainService) {
        this.world = world;
        this.virtualExecutor = virtualExecutor;
        this.npcBrainService = npcBrainService;
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        System.out.println("[WS] Client connected: " + ctx.channel().remoteAddress());
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, TextWebSocketFrame frame) {
        try {
            JsonNode msg = PacketCodec.decode(frame.text());
            String type = msg.path("type").asText("");
            long seq = msg.path("seq").asLong(0L);
            JsonNode payload = msg.path("payload");

            switch (type) {
                case "C2S_AUTH" -> handleAuthAsync(ctx.channel(), payload);
                case "C2S_MOVE" -> handleMove(ctx.channel(), payload, seq);
                case "C2S_ATTACK" -> handleAttack(ctx.channel(), payload);
                case "C2S_NPC_CHAT" -> handleNpcChat(ctx.channel(), payload);
                default -> ctx.channel().writeAndFlush(new TextWebSocketFrame(
                        PacketCodec.encodeError("UNKNOWN_PACKET", "Unsupported packet type: " + type)));
            }
        } catch (Exception e) {
            ctx.channel().writeAndFlush(new TextWebSocketFrame(
                    PacketCodec.encodeError("INVALID_JSON", e.getMessage())));
        }
    }

    private void handleAuthAsync(Channel channel, JsonNode payload) {
        String username = payload.path("username").asText("adventurer");
        String classId = payload.path("classId").asText("Bladeborn");

        virtualExecutor.submit(() -> {
            if (!channel.isActive()) {
                return;
            }
            PlayerState player = world.authenticatePlayer(channel, username, classId);
            try {
                String welcomeJson = PacketCodec.encodeWelcome(
                        player.snapshot(), GameWorld.DEFAULT_MAP_ID, GameWorld.TICK_RATE);
                channel.writeAndFlush(new TextWebSocketFrame(welcomeJson));
            } catch (Exception e) {
                channel.writeAndFlush(new TextWebSocketFrame(
                        PacketCodec.encodeError("AUTH_FAILED", e.getMessage())));
            }
        });
    }

    private void handleMove(Channel channel, JsonNode payload, long seq) {
        double dx = payload.path("dx").asDouble(0.0);
        double dy = payload.path("dy").asDouble(0.0);
        String facing = payload.path("facing").asText("down");
        boolean sprint = payload.path("sprint").asBoolean(false);
        world.updateMoveInput(channel.id(), dx, dy, facing, sprint, seq);
    }

    private void handleAttack(Channel channel, JsonNode payload) {
        String skillId = payload.path("skillId").asText("basic_slash");
        JsonNode targetNode = payload.path("targetId");
        String targetId = targetNode.isMissingNode() || targetNode.isNull() ? null : targetNode.asText(null);
        world.handleAttack(channel.id(), skillId, targetId);
    }

    private void handleNpcChat(Channel channel, JsonNode payload) {
        String playerId = world.getPlayerId(channel.id());
        if (playerId == null) {
            channel.writeAndFlush(new TextWebSocketFrame(
                    PacketCodec.encodeError("UNAUTHENTICATED", "Authenticate before chatting with NPCs")));
            return;
        }
        String npcId = payload.path("npcId").asText("elder_rowan");
        String message = payload.path("message").asText("");
        try {
            channel.writeAndFlush(new TextWebSocketFrame(PacketCodec.encodeNpcTyping(npcId, true)));
        } catch (Exception ignored) {
        }

        npcBrainService.chatAsync(npcId, playerId, message)
                .thenAccept(reply -> {
                    if (channel.isActive()) {
                        try {
                            channel.writeAndFlush(new TextWebSocketFrame(PacketCodec.encodeNpcReply(reply)));
                        } catch (Exception e) {
                            channel.writeAndFlush(new TextWebSocketFrame(
                                    PacketCodec.encodeError("NPC_REPLY_FAILED", e.getMessage())));
                        }
                    }
                })
                .exceptionally(ex -> {
                    if (channel.isActive()) {
                        channel.writeAndFlush(new TextWebSocketFrame(
                                PacketCodec.encodeError("NPC_BRAIN_ERROR", ex.getMessage())));
                    }
                    return null;
                });
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        world.removePlayer(ctx.channel().id());
        System.out.println("[WS] Client disconnected: " + ctx.channel().remoteAddress());
    }
}
