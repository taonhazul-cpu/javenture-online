# Javenture Online — Project Rules & Context (`.gemini/GEMINI.md`)

> **Bắt buộc:** Đọc file này đầu tiên trước khi chỉnh sửa code hoặc thêm tính năng mới.

## 1. Tổng quan dự án
- **Tên dự án:** Javenture Online (AI-powered 16-bit 2D MMORPG)
- **Kiến trúc tổng thể:**
  - `backend-java/`: Game server real-time viết bằng **Java (Netty)**, xử lý kết nối WebSocket/TCP, game loop, combat, đồng bộ trạng thái (state sync), và tích hợp AI behavior.
  - `client-app/`: Game client **Godot 4.x** (2D Pixel Art 16-bit), kết nối tới server qua WebSocket.
  - `ai-pipeline/`: **Python** scripts để sinh sprite/tileset 16-bit và huấn luyện/tinh chỉnh AI cho quái vật & NPC.
  - `docs/`: Nguồn chân lý (Source of Truth) về thiết kế game (`GAME_DESIGN.md`) và giao thức mạng (`NETWORK_PROTOCOL.md`).

## 2. Nguyên tắc làm việc bắt buộc
1. **Protocol-First:** Mọi thay đổi về gói tin giữa `backend-java` và `client-app` **phải** được cập nhật trong `docs/NETWORK_PROTOCOL.md` trước hoặc đồng thời với code.
2. **Server-Authoritative:** Mọi tính toán quan trọng (di chuyển hợp lệ, sát thương, HP, drop item, hành vi quái) do `backend-java` quyết định; `client-app` chỉ gửi input và nội suy hiển thị.
3. **Đồng bộ dữ liệu:** Chỉ số quái vật, NPC, kỹ năng phải bám sát `docs/GAME_DESIGN.md`.
4. **Tách biệt AI nặng:** Việc sinh asset 16-bit và training model chạy offline/async trong `ai-pipeline/`, không block game loop trên Netty.

## 3. Quy ước code & thư mục
- **Java (`backend-java/`):** Java 21+, Maven, Netty 4.x. Package gốc `com.javenture`.
- **Godot (`client-app/`):** GDScript chuẩn Godot 4.x, pixel-art snap (`nearest` texture filter).
- **Python (`ai-pipeline/`):** Python 3.10+, tách riêng script `assets/` và `training/`.


# Project Context: AI-Driven 16-Bit MMORPG

## Tech Stack
- **Backend:** Java 21, Netty (WebSocket/TCP game loop), Spring Boot (REST API), PostgreSQL, Redis.
- **Client:** [Điền engine bạn chọn: VD: libGDX / Godot / React Native Expo + WebView Canvas].
- **AI Services:**
  - Asset Gen: Python script calling Pixel Art diffusion models -> outputs 16x16 / 32x32 PNG sprite sheets.
  - NPC Brain: LLM API with Redis memory store.
  - Monster Learning: Utility AI weights stored in DB, updated offline via Python combat-log analyzer.

## Coding Rules for Gemini
1. Always check `docs/NETWORK_PROTOCOL.md` before modifying packet structures on either Java or Client.
2. Keep Java game loop non-blocking; never call external LLM APIs directly inside the main tick thread (use async CompletableFuture / Virtual Threads).
3. All pixel art assets must follow power-of-two sprite sheet dimensions.
4. When creating a new feature, generate unit tests for Java logic automatically.