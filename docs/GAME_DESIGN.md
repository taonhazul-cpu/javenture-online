# Game Design Document — Javenture Online

> **Thể loại:** AI-Driven 16-bit Top-Down MMORPG  
> **Góc nhìn:** Top-down 2D (3/4 overhead), lưới tile `16x16` px, sprite nhân vật/quái `16x16` hoặc `32x32` px (power-of-two sprite sheets).  
> **Đặc trưng cốt lõi:** NPC tự suy nghĩ (LLM + Redis Memory) và Quái vật học từ thất bại (Utility AI + Combat-Log Analyzer).

---

## 1. Cốt truyện Thế giới (World Lore)

### 1.1. Bối cảnh: Lục địa Aetheria & Dị biến *Echoes of Mind*
Hàng thế kỷ trước, lục địa **Aetheria** được duy trì bởi **Lõi Cộng Hưởng (The Resonance Core)** — một cỗ máy ma thuật cổ đại giữ cân bằng giữa con người, quái thú và dòng chảy nguyên tố.

Trong sự kiện **Đại Phân Rã (The Great Fracture)**, Lõi Cộng Hưởng vỡ thành hàng ngàn mảnh ký ức và rơi xuống khắp thế giới:
- **Với cư dân (NPC):** Những mảnh ký ức đánh thức nhận thức độc lập. NPC không còn lặp lại những câu thoại vô hồn; họ nhớ người chơi đã giúp hay phản bội mình, tự bàn tán về tin tức trong làng, và tự đưa ra quyết định (tăng giá, giảm giá, nhờ vả, hoặc cảnh báo nguy hiểm).
- **Với quái vật:** Mảnh ký ức khiến sinh vật hoang dã sở hữu **bản năng thích nghi tập thể**. Mỗi lần một con quái bị hạ gục, nỗi đau và cách nó thất bại được truyền lại vào mạng lưới cộng hưởng của vùng đất. Thế hệ quái sau sẽ biết né đòn cũ, đổi mục tiêu, hoặc gọi đồng đội vây bắt người chơi.

### 1.2. Các khu vực khởi đầu
| Khu vực | Cấp độ gợi ý | Mô tả & Điểm nhấn AI |
| :--- | :---: | :--- |
| **Làng Oakhaven** | 1 – 5 | Khu vực an toàn đầu game. Nơi sinh sống của các NPC có lịch trình ngày/đêm và trí nhớ riêng. |
| **Rừng Whisperwood** | 3 – 10 | Rừng rêu phủ 16-bit. Slime và Goblin bắt đầu học cách né tầm đánh hoặc bao vây người chơi đi lẻ. |
| **Di tích Ironhollow** | 10 – 20 | Tàn tích cổ đại chứa mảnh Lõi Cộng Hưởng; quái vật có thể phối hợp chiến thuật theo nhóm (tank + ranged). |

---

## 2. Hệ thống Chỉ số Cơ bản (Core Stat System)

Tất cả tính toán chỉ số và sát thương đều là **Server-Authoritative** (tính tại `backend-java`).

### 2.1. Chỉ số gốc (Primary Stats)
- **STR (Strength):** Tăng sát thương vật lý (`ATK`) và khả năng xuyên giáp nhẹ.
- **AGI (Agility):** Tăng tốc độ di chuyển (`SPD`), tốc độ đánh (`ATK_SPD`) và tỉ lệ chí mạng (`CRIT%`).
- **INT (Intelligence):** Tăng sát thương phép (`MATK`), lượng mana tối đa (`MP`) và tốc độ hồi mana.
- **VIT (Vitality):** Tăng máu tối đa (`HP`) và phòng thủ vật lý (`DEF`).

### 2.2. Chỉ số dẫn xuất (Derived Stats)
Công thức chuẩn dùng chung cho Player và Monster:

| Chỉ số | Công thức cơ bản | Ý nghĩa |
| :--- | :--- | :--- |
| `MaxHP` | `50 + (VIT * 12) + (Level * 10)` | Máu tối đa |
| `MaxMP` | `30 + (INT * 10) + (Level * 5)` | Năng lượng dùng kỹ năng |
| `ATK` | `5 + (STR * 2.2) + WeaponATK` | Sát thương vật lý cơ bản |
| `MATK` | `5 + (INT * 2.4) + StaffMATK` | Sát thương phép thuật cơ bản |
| `DEF` | `2 + (VIT * 1.1) + ArmorDEF` | Giảm sát thương vật lý nhận vào |
| `MDEF` | `2 + (INT * 0.8) + ArmorMDEF` | Giảm sát thương phép nhận vào |
| `SPD` | `80 + (AGI * 1.5)` *(px/giây)* | Tốc độ di chuyển trên bản đồ top-down |
| `CRIT%` | `min(50%, 5% + AGI * 0.4%)` | Tỉ lệ gây sát thương x1.5 |

**Công thức sát thương cơ bản:**
$$\text{Damage} = \max\Big(1,\ \text{SkillPower} \times \frac{\text{ATK}}{\text{ATK} + \text{TargetDEF}}\Big) \times \text{CritMultiplier}$$

### 2.3. Hệ thống Class Khởi đầu (Player Classes)
| Class | Vai trò | STR | AGI | INT | VIT | Vũ khí & Lối chơi |
| :--- | :--- | :---: | :---: | :---: | :---: | :--- |
| **Bladeborn** | Đấu sĩ cận chiến | 8 | 5 | 2 | 8 | Kiếm/Khiên — Chịu đòn tốt, khống chế cự ly gần. |
| **Arcanist** | Pháp sư tầm xa | 2 | 4 | 10 | 4 | Trượng phép — Sát thương diện rộng, cần giữ khoảng cách (kiting). |
| **Shadowstep** | Sát thủ cơ động | 6 | 10 | 3 | 4 | Song đoản kiếm — Tốc độ cao, dồn sát thương chí mạng, né đòn. |

---

## 3. Hệ thống Quái vật Học từ Thất bại (Monster Learning System)

Quái vật không dùng FSM (Finite State Machine) cứng nhắc mà dùng **Utility AI** (tính điểm hữu dụng cho từng hành động mỗi tick).

### 3.1. Bộ trọng số Utility AI (lưu trong PostgreSQL)
Mỗi chủng loại quái (`monster_species_id`) có một vector trọng số `0.0 -> 2.0`:
- `w_chase`: Xu hướng lao thẳng vào mục tiêu gần nhất.
- `w_flank`: Xu hướng đi vòng sang sườn/sau lưng thay vì đi thẳng.
- `w_dodge_projectile`: Xu hướng né ngang (strafe) khi phát hiện đòn đánh tầm xa.
- `w_call_ally`: Xu hướng hú gọi đồng đội trong bán kính khi HP < 40%.
- `w_focus_low_hp`: Xu hướng ưu tiên tấn công người chơi ít máu hoặc pháp sư đứng sau.
- `w_retreat`: Xu hướng lùi lại giữ khoảng cách chờ hồi chiêu / đồng đội.

### 3.2. Vòng lặp Học từ Thất bại (Offline Learning Loop)
1. **Ghi nhận thất bại (Java Server):** Khi quái chết, server ghi một bản ghi `CombatDeathLog` bất đồng bộ (không block game loop):
   - Quái chết bởi loại sát thương nào (`MELEE` / `RANGED` / `AOE`).
   - Khoảng cách trung bình tới kẻ giết mình (bị thả diều hay bị áp sát?).
   - Quái có kịp gây sát thương hay chết trong trạng thái bị khống chế?
2. **Phân tích & Cập nhật (Python `ai-pipeline`):** Script chạy định kỳ đọc `CombatDeathLog` từ PostgreSQL:
   - Nếu `goblin_scout` chết > 60% do bị `RANGED` thả diều -> tăng `w_dodge_projectile` và `w_flank`, giảm `w_chase` thẳng mặt.
   - Nếu `slime_green` chết quá nhanh khi đi lẻ -> tăng `w_call_ally`.
3. **Nạp lại vào Game (Hot-Reload):** Server định kỳ đồng bộ trọng số mới. Quái vật sinh ra ở đợt tiếp theo sẽ thể hiện hành vi thông minh hơn rõ rệt.

### 3.3. Mẫu Quái vật Khởi tạo
| ID | Tên | HP | ATK | DEF | SPD | Đặc điểm học tập ban đầu |
| :--- | :--- | :---: | :---: | :---: | :---: | :--- |
| `slime_green` | Green Slime | 45 | 6 | 2 | 55 | Chậm, thích đi theo bầy (`w_call_ally` cao dần nếu bị farm nhiều). |
| `goblin_scout` | Goblin Scout | 90 | 14 | 5 | 85 | Nhanh nhẹn, biết học `w_flank` và `w_dodge_projectile` để áp sát Arcanist. |
| `iron_golem` | Iron Golem | 260 | 24 | 18 | 45 | Trâu bò, học `w_focus_low_hp` để trừng phạt người chơi đứng sai vị trí. |

---

## 4. Hệ thống NPC Tự Suy Nghĩ (Autonomous Cognitive NPCs)

### 4.1. Kiến trúc Trí tuệ NPC
- **Persona (PostgreSQL):** Tên, nghề nghiệp, tính cách, mục tiêu sống, kiến thức về thế giới Aetheria.
- **Memory Store (Redis):** Lưu ký ức ngắn hạn & quan hệ với từng `playerId`:
  - `trust_score` (`-100` đến `+100`)
  - `mood` (`FRIENDLY`, `NEUTRAL`, `SUSPICIOUS`, `ANGRY`, `EXCITED`)
  - Tóm tắt 5–10 cuộc trò chuyện/hành động gần nhất của người chơi với NPC đó.
- **Non-blocking Inference:** Khi người chơi chat với NPC, Netty đẩy tác vụ gọi LLM API sang **Virtual Thread / `CompletableFuture`** để giữ game loop 20 ticks/s luôn mượt mà.

### 4.2. Hành vi tự chủ (Autonomous Behavior)
- **Lịch trình & Suy nghĩ nền:** NPC tự di chuyển trong làng (sáng mở sạp, tối vào quán trọ) và tự phản ứng khi trạng thái thế giới thay đổi (vd: nếu tỷ lệ quái tiến hóa ở Rừng Whisperwood tăng cao, NPC thợ rèn có thể chủ động cảnh báo và giao nhiệm vụ thu thập nguyên liệu).
- **Mẫu NPC Khởi tạo:**
  - `elder_rowan` (**Trưởng làng Rowan**): Trầm ổn, nắm giữ truyền thuyết về Lõi Cộng Hưởng, giao nhiệm vụ điều tra dị biến.
  - `blacksmith_kael` (**Thợ rèn Kael**): Nóng tính nhưng trọng nghĩa, nhớ tên những ai hay mang quặng về bán và giảm giá cho người có `trust_score >= 30`.
