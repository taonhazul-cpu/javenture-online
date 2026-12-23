package com.javenture.protocol;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.javenture.ai.NpcBrainService;
import com.javenture.model.MonsterState;
import com.javenture.model.NpcState;
import com.javenture.model.PlayerState;

import java.util.List;

/**
 * JSON packet encoder/decoder conforming to docs/NETWORK_PROTOCOL.md.
 */
public final class PacketCodec {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PacketCodec() {
    }

    public static JsonNode decode(String rawJson) throws JsonProcessingException {
        return MAPPER.readTree(rawJson);
    }

    public static String encodeWelcome(PlayerState.Snapshot self, String mapId, int tickRate) throws JsonProcessingException {
        ObjectNode root = envelope("S2C_WELCOME", null);
        ObjectNode payload = root.putObject("payload");
        payload.put("playerId", self.id());
        payload.put("mapId", mapId);
        payload.put("spawnX", self.x());
        payload.put("spawnY", self.y());
        payload.put("tickRate", tickRate);

        ObjectNode stats = payload.putObject("stats");
        stats.put("hp", self.hp());
        stats.put("maxHp", self.maxHp());
        stats.put("mp", self.mp());
        stats.put("maxMp", self.maxMp());
        stats.put("spd", self.spd());

        return MAPPER.writeValueAsString(root);
    }

    public static String encodeWorldState(
            long lastProcessedSeq,
            List<PlayerState.Snapshot> players,
            List<MonsterState.Snapshot> monsters,
            List<NpcState> npcs
    ) throws JsonProcessingException {
        ObjectNode root = envelope("S2C_WORLD_STATE", null);
        ObjectNode payload = root.putObject("payload");
        payload.put("lastProcessedSeq", lastProcessedSeq);

        ArrayNode playersArr = payload.putArray("players");
        for (PlayerState.Snapshot p : players) {
            ObjectNode pNode = playersArr.addObject();
            pNode.put("id", p.id());
            pNode.put("name", p.name());
            pNode.put("classId", p.classId());
            pNode.put("x", p.x());
            pNode.put("y", p.y());
            pNode.put("facing", p.facing());
            pNode.put("hp", p.hp());
            pNode.put("maxHp", p.maxHp());
            pNode.put("state", p.state());
        }

        ArrayNode monstersArr = payload.putArray("monsters");
        for (MonsterState.Snapshot m : monsters) {
            if (m.hp() <= 0) {
                continue;
            }
            ObjectNode mNode = monstersArr.addObject();
            mNode.put("id", m.id());
            mNode.put("speciesId", m.speciesId());
            mNode.put("x", m.x());
            mNode.put("y", m.y());
            mNode.put("facing", m.facing());
            mNode.put("hp", m.hp());
            mNode.put("maxHp", m.maxHp());
            mNode.put("aiState", m.aiState());
            mNode.put("adaptationLevel", m.adaptationLevel());
        }

        ArrayNode npcsArr = payload.putArray("npcs");
        for (NpcState n : npcs) {
            ObjectNode nNode = npcsArr.addObject();
            nNode.put("id", n.id());
            nNode.put("name", n.name());
            nNode.put("x", n.x());
            nNode.put("y", n.y());
            nNode.put("facing", n.facing());
            nNode.put("mood", n.mood());
            nNode.put("activity", n.activity());
        }
        return MAPPER.writeValueAsString(root);
    }

    public static String encodeCombatEvent(
            String attackerId,
            String targetId,
            String skillId,
            int damage,
            boolean isCrit,
            int targetHp,
            int targetMaxHp,
            double hitX,
            double hitY
    ) throws JsonProcessingException {
        ObjectNode root = envelope("S2C_COMBAT_EVENT", null);
        ObjectNode payload = root.putObject("payload");
        payload.put("attackerId", attackerId);
        payload.put("targetId", targetId);
        payload.put("skillId", skillId);
        payload.put("damage", damage);
        payload.put("isCrit", isCrit);
        payload.put("targetHp", targetHp);
        payload.put("targetMaxHp", targetMaxHp);
        payload.put("hitX", hitX);
        payload.put("hitY", hitY);
        return MAPPER.writeValueAsString(root);
    }

    public static String encodeEntityDeath(
            String entityId,
            String killerId,
            int expGained,
            String dropItemId,
            String learningTag
    ) throws JsonProcessingException {
        ObjectNode root = envelope("S2C_ENTITY_DEATH", null);
        ObjectNode payload = root.putObject("payload");
        payload.put("entityId", entityId);
        payload.put("entityKind", "MONSTER");
        payload.put("killerId", killerId);
        payload.put("expGained", expGained);
        ArrayNode drops = payload.putArray("drops");
        if (dropItemId != null) {
            ObjectNode d = drops.addObject();
            d.put("itemId", dropItemId);
            d.put("qty", 1);
        }
        payload.put("learningTag", learningTag);
        return MAPPER.writeValueAsString(root);
    }

    public static String encodeNpcTyping(String npcId, boolean isTyping) throws JsonProcessingException {
        ObjectNode root = envelope("S2C_NPC_TYPING", null);
        ObjectNode payload = root.putObject("payload");
        payload.put("npcId", npcId);
        payload.put("isTyping", isTyping);
        return MAPPER.writeValueAsString(root);
    }

    public static String encodeNpcReply(NpcBrainService.NpcReply reply) throws JsonProcessingException {
        ObjectNode root = envelope("S2C_NPC_REPLY", null);
        ObjectNode payload = root.putObject("payload");
        payload.put("npcId", reply.npcId());
        payload.put("replyText", reply.replyText());
        payload.put("mood", reply.mood());
        payload.put("trustDelta", reply.trustDelta());
        payload.put("newTrustScore", reply.newTrustScore());
        payload.putNull("offeredAction");
        return MAPPER.writeValueAsString(root);
    }

    public static String encodeError(String code, String message) {
        try {
            ObjectNode root = envelope("S2C_ERROR", null);
            ObjectNode payload = root.putObject("payload");
            payload.put("code", code);
            payload.put("message", message);
            return MAPPER.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            return "{\"type\":\"S2C_ERROR\",\"ts\":" + System.currentTimeMillis()
                    + ",\"payload\":{\"code\":\"INTERNAL_ERROR\",\"message\":\"Serialization failed\"}}";
        }
    }

    private static ObjectNode envelope(String type, Long seq) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("type", type);
        if (seq != null) {
            root.put("seq", seq);
        }
        root.put("ts", System.currentTimeMillis());
        return root;
    }
}
