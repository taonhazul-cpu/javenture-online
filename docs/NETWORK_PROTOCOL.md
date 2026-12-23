# Network Protocol Specification — Javenture Online

> **Nguyên tắc bắt buộc (Protocol-First):** Mọi thay đổi cấu trúc gói tin ở `backend-java` (Netty) hoặc `client-app` (Godot) đều phải cập nhật tại đây trước.

---

## 1. Tổng quan Truyền tải (Transport & Framing)
- **Giao thức:** WebSocket (`ws://<host>:8080/ws`) trên **Netty 4.x**.
- **Định dạng:** JSON UTF-8 (có thể chuyển sang Binary/MessagePack ở giai đoạn tối ưu sau mà vẫn giữ nguyên schema logic).
- **Mô hình:** **Server-Authoritative** — Client gửi input, Server kiểm tra hợp lệ, tính toán va chạm/sát thương và phát sóng trạng thái.
- **Tick Rate Server:** `20 ticks/giây` (`50ms/tick`).
- **Xử lý AI bất đồng bộ:** Các gói tin gọi LLM cho NPC (`C2S_NPC_CHAT`) không được phép làm nghẽn tick loop; server phản hồi ngay trạng thái chờ (`S2C_NPC_TYPING`) và trả kết quả (`S2C_NPC_REPLY`) khi Virtual Thread hoàn tất.

---

## 2. Cấu trúc Khung Gói tin Chuẩn (Packet Envelope)

Mọi gói tin 2 chiều (C2S và S2C) đều tuân theo cấu trúc gốc:

```json
{
  "type": "PACKET_TYPE",
  "seq": 42,
  "ts": 1734140000123,
  "payload": {}
}
```

| Trường | Kiểu | Bắt buộc | Mô tả |
| :--- | :--- | :---: | :--- |
| `type` | `string` | Có | Tên định danh gói tin (`C2S_*` hoặc `S2C_*`). |
| `seq` | `long` | Tùy chọn | Số thứ tự gói tin (dùng cho client-side prediction & ACK). |
| `ts` | `long` | Có | Unix timestamp (milliseconds). |
| `payload` | `object` | Có | Dữ liệu chi tiết theo từng `type`. |

---

## 3. Kết nối & Xác thực (Handshake)

### `C2S_AUTH` — Client yêu cầu vào thế giới
```json
{
  "type": "C2S_AUTH",
  "seq": 1,
  "ts": 1734140000000,
  "payload": {
    "username": "hero01",
    "token": "jwt-or-dev-token",
    "classId": "Bladeborn"
  }
}
```

### `S2C_WELCOME` — Server xác nhận & cấp vị trí khởi tạo
```json
{
  "type": "S2C_WELCOME",
  "ts": 1734140000050,
  "payload": {
    "playerId": "p_1001",
    "mapId": "oakhaven_village",
    "spawnX": 160.0,
    "spawnY": 128.0,
    "tickRate": 20,
    "stats": {
      "hp": 146,
      "maxHp": 146,
      "mp": 50,
      "maxMp": 50,
      "spd": 87.5
    }
  }
}
```

### `S2C_ERROR` — Thông báo lỗi từ Server
```json
{
  "type": "S2C_ERROR",
  "ts": 1734140000090,
  "payload": {
    "code": "INVALID_ACTION",
    "message": "Target is out of range"
  }
}
```

---

## 4. Gói tin Di chuyển & Đồng bộ Thế giới (Movement & World Sync)

### `C2S_MOVE` — Client gửi vector di chuyển (Top-Down)
Client gửi mỗi khi vector hướng thay đổi hoặc theo chu kỳ input (ví dụ 20 Hz). Server tự kiểm tra tốc độ tối đa (`SPD`) và va chạm bản đồ để chống hack speed/xuyên tường.

```json
{
  "type": "C2S_MOVE",
  "seq": 105,
  "ts": 1734140005000,
  "payload": {
    "dx": 0.707,
    "dy": -0.707,
    "facing": "right",
    "sprint": false
  }
}
```
- `dx`, `dy`: Vector hướng chuẩn hóa trong khoảng `[-1.0, 1.0]` (`0, 0` khi đứng yên).
- `facing`: `"up" | "down" | "left" | "right"`.

### `S2C_WORLD_STATE` — Server phát sóng trạng thái khu vực (AOI Snapshot)
Gửi định kỳ theo tick (20 Hz) cho các thực thể nằm trong vùng nhìn (Area of Interest) của người chơi.

```json
{
  "type": "S2C_WORLD_STATE",
  "ts": 1734140005050,
  "payload": {
    "lastProcessedSeq": 105,
    "players": [
      {
        "id": "p_1001",
        "name": "hero01",
        "classId": "Bladeborn",
        "x": 164.2,
        "y": 123.8,
        "facing": "right",
        "hp": 146,
        "maxHp": 146,
        "state": "MOVING"
      }
    ],
    "monsters": [
      {
        "id": "m_201",
        "speciesId": "goblin_scout",
        "x": 240.0,
        "y": 140.0,
        "facing": "left",
        "hp": 72,
        "maxHp": 90,
        "aiState": "FLANKING",
        "adaptationLevel": 3
      }
    ],
    "npcs": [
      {
        "id": "elder_rowan",
        "name": "Elder Rowan",
        "x": 120.0,
        "y": 96.0,
        "facing": "down",
        "mood": "NEUTRAL",
        "activity": "PATROLLING"
      }
    ]
  }
}
```

---

## 5. Gói tin Đánh nhau & Học tập Quái vật (Combat & Learning)

### `C2S_ATTACK` — Client yêu cầu tấn công / dùng kỹ năng
```json
{
  "type": "C2S_ATTACK",
  "seq": 112,
  "ts": 1734140006000,
  "payload": {
    "skillId": "basic_slash",
    "targetId": "m_201",
    "dirX": 1.0,
    "dirY": 0.0
  }
}
```
- `targetId`: Có thể `null` đối với đòn đánh định hướng (skillshot / chém quét theo `dirX, dirY`).

### `S2C_COMBAT_EVENT` — Server thông báo kết quả đòn đánh
Phát sóng cho tất cả người chơi trong vùng nhìn để hiển thị animation, số damage bay lên và âm thanh 16-bit.

```json
{
  "type": "S2C_COMBAT_EVENT",
  "ts": 1734140006050,
  "payload": {
    "attackerId": "p_1001",
    "targetId": "m_201",
    "skillId": "basic_slash",
    "damage": 24,
    "isCrit": true,
    "targetHp": 48,
    "targetMaxHp": 90,
    "hitX": 240.0,
    "hitY": 140.0
  }
}
```

### `S2C_ENTITY_DEATH` — Thực thể bị hạ gục & Ghi nhận bài học AI
```json
{
  "type": "S2C_ENTITY_DEATH",
  "ts": 1734140008100,
  "payload": {
    "entityId": "m_201",
    "entityKind": "MONSTER",
    "killerId": "p_1001",
    "expGained": 35,
    "drops": [
      { "itemId": "goblin_ear", "qty": 1 }
    ],
    "learningTag": "LOGGED_RANGED_KITE_DEATH"
  }
}
```

---

## 6. Gói tin Chat & Tương tác NPC Tự Suy Nghĩ (Autonomous NPC Chat)

### `C2S_NPC_CHAT` — Người chơi trò chuyện với NPC
```json
{
  "type": "C2S_NPC_CHAT",
  "seq": 120,
  "ts": 1734140010000,
  "payload": {
    "npcId": "blacksmith_kael",
    "message": "Dạo này lũ Goblin ở rừng Whisperwood khôn lên nhiều quá, ông có vũ khí nào ổn không?"
  }
}
```

### `S2C_NPC_TYPING` — Server báo NPC đang suy nghĩ (Async LLM)
Gửi ngay lập tức để client hiện hiệu ứng bong bóng `"..."` trên đầu NPC trong lúc Virtual Thread chờ LLM API + Redis Memory.

```json
{
  "type": "S2C_NPC_TYPING",
  "ts": 1734140010020,
  "payload": {
    "npcId": "blacksmith_kael",
    "isTyping": true
  }
}
```

### `S2C_NPC_REPLY` — Câu trả lời từ Trí tuệ NPC
```json
{
  "type": "S2C_NPC_REPLY",
  "ts": 1734140011200,
  "payload": {
    "npcId": "blacksmith_kael",
    "replyText": "Ta nghe nói chúng bắt đầu né tên giỏi lắm rồi. Nếu cậu mang về 5 mảnh quặng sắt từ Ironhollow, ta sẽ rèn riêng cho cậu thanh đoản kiếm mới.",
    "mood": "EXCITED",
    "trustDelta": 5,
    "newTrustScore": 35,
    "offeredAction": {
      "actionType": "DYNAMIC_QUEST",
      "actionId": "q_kael_iron_01",
      "label": "Nhận nhiệm vụ: Thu thập 5 quặng sắt"
    }
  }
}
```
- `offeredAction`: Có thể `null`, hoặc là `"OPEN_SHOP"`, `"DYNAMIC_QUEST"`, `"GRANT_BUFF"` tùy theo suy luận của NPC.

### `S2C_NPC_AMBIENT` — NPC tự suy nghĩ & nói bâng quơ theo sự kiện thế giới
Phát sóng khi NPC tự kích hoạt hành vi nền (không cần người chơi chat trước).

```json
{
  "type": "S2C_NPC_AMBIENT",
  "ts": 1734140020000,
  "payload": {
    "npcId": "elder_rowan",
    "bubbleText": "Gió từ rừng Whisperwood hôm nay lạ lắm... lũ quái lại vừa học được điều gì mới sao?",
    "mood": "SUSPICIOUS"
  }
}
```
