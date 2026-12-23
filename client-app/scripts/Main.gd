extends Node2D

## Main scene controller: 640x360 16-bit MMORPG client.
## Supports Move-while-looting (WASD/Arrows/Joystick), Hotbar 1-8, Inventory (I),
## Peripheral Danger Vignette, Minimap, Quest Tracker, and NPC Chat (E).

const SEND_INTERVAL: float = 0.05 # 20 Hz

@onready var network_client: Node = $NetworkClient
@onready var camera: Camera2D = $Camera2D
@onready var joystick: Control = $HUD/VirtualJoystick
@onready var minimap: Control = $HUD/Minimap16Bit
@onready var hud_overlay: Control = $HUD/Hud16Bit
@onready var inventory_panel: Control = $HUD/InventoryPanel
@onready var chat_panel: PanelContainer = $HUD/NpcChatPanel
@onready var chat_title: Label = $HUD/NpcChatPanel/VBox/Header/NpcNameLabel
@onready var chat_log: RichTextLabel = $HUD/NpcChatPanel/VBox/ChatLog
@onready var chat_input: LineEdit = $HUD/NpcChatPanel/VBox/InputRow/ChatInput

var _players: Dictionary = {}
var _monsters: Dictionary = {}
var _npcs: Dictionary = {}
var _floating_texts: Array = []
var _textures: Dictionary = {}
var _anim_time: float = 0.0

var _last_sent_dir: Vector2 = Vector2.ZERO
var _last_facing: String = "down"
var _send_timer: float = 0.0
var _active_npc_id: String = "elder_rowan"
var _chat_collapsed: bool = false
var _chat_tab: String = "ALL"


func _ready() -> void:
	_load_sprite_sheets()
	network_client.connected_to_server.connect(_on_connected)
	network_client.welcome_received.connect(_on_welcome)
	network_client.world_state_received.connect(_on_world_state)
	network_client.combat_event_received.connect(_on_combat_event)
	network_client.entity_death_received.connect(_on_entity_death)
	network_client.npc_typing_received.connect(_on_npc_typing)
	network_client.npc_reply_received.connect(_on_npc_reply)
	network_client.disconnected_from_server.connect(_on_disconnected)

	hud_overlay.hotbar_triggered.connect(_on_hotbar_slot)
	hud_overlay.quick_menu_pressed.connect(_on_quick_menu)
	inventory_panel.item_used.connect(_on_inventory_item_used)
	inventory_panel.link_item_to_chat.connect(_on_link_item_to_chat)
	inventory_panel.visible = false
	chat_panel.visible = true
	_append_system_log("Ket noi toi Làng Oakhaven...")


func _unhandled_input(event: InputEvent) -> void:
	if chat_input.has_focus():
		if event.is_action_pressed("ui_cancel"):
			chat_input.release_focus()
		return

	if event is InputEventKey and event.pressed and not event.echo:
		var ke: InputEventKey = event
		if ke.keycode == KEY_I:
			inventory_panel.visible = not inventory_panel.visible
			inventory_panel.queue_redraw()
		elif ke.keycode == KEY_ESCAPE and inventory_panel.visible:
			inventory_panel.visible = false
		elif ke.keycode == KEY_SPACE:
			_trigger_attack("basic_slash")
		elif ke.keycode == KEY_E:
			_toggle_nearest_npc_chat()
		elif ke.keycode >= KEY_1 and ke.keycode <= KEY_8:
			_on_hotbar_slot(ke.keycode - KEY_1)


func _process(delta: float) -> void:
	_anim_time += delta
	# Move while looting: WASD/Arrows keep working even when Inventory is open!
	if not chat_input.has_focus():
		_process_movement_input(delta)
	_interpolate_entities(delta)
	_update_floating_texts(delta)
	_check_danger_vignette()
	queue_redraw()


func _load_sprite_sheets() -> void:
	var base: String = "res://assets/dungeon_quest/frames/"
	var anim_sets: Dictionary = {
		"bladeborn_idle": ["knight_m_idle_anim_f0", "knight_m_idle_anim_f1", "knight_m_idle_anim_f2", "knight_m_idle_anim_f3"],
		"bladeborn_run": ["knight_m_run_anim_f0", "knight_m_run_anim_f1", "knight_m_run_anim_f2", "knight_m_run_anim_f3"],
		"slime_green_idle": ["swampy_anim_f0", "swampy_anim_f1", "swampy_anim_f2", "swampy_anim_f3"],
		"slime_green_run": ["swampy_anim_f0", "swampy_anim_f1", "swampy_anim_f2", "swampy_anim_f3"],
		"goblin_scout_idle": ["goblin_idle_anim_f0", "goblin_idle_anim_f1", "goblin_idle_anim_f2", "goblin_idle_anim_f3"],
		"goblin_scout_run": ["goblin_run_anim_f0", "goblin_run_anim_f1", "goblin_run_anim_f2", "goblin_run_anim_f3"],
		"elder_rowan_idle": ["doc_idle_anim_f0", "doc_idle_anim_f1", "doc_idle_anim_f2", "doc_idle_anim_f3"],
		"blacksmith_kael_idle": ["dwarf_m_idle_anim_f0", "dwarf_m_idle_anim_f1", "dwarf_m_idle_anim_f2", "dwarf_m_idle_anim_f3"],
	}
	for key in anim_sets.keys():
		var frames: Array[Texture2D] = []
		for fname in anim_sets[key]:
			var p: String = "%s%s.png" % [base, str(fname)]
			if ResourceLoader.exists(p):
				frames.append(load(p))
		if not frames.is_empty():
			_textures[key] = frames
	var sword_path: String = base + "weapon_knight_sword.png"
	if ResourceLoader.exists(sword_path):
		_textures["hero_weapon"] = load(sword_path)


func _process_movement_input(delta: float) -> void:
	var dir := Vector2.ZERO
	if Input.is_action_pressed("ui_right") or Input.is_key_pressed(KEY_D):
		dir.x += 1.0
	if Input.is_action_pressed("ui_left") or Input.is_key_pressed(KEY_A):
		dir.x -= 1.0
	if Input.is_action_pressed("ui_down") or Input.is_key_pressed(KEY_S):
		dir.y += 1.0
	if Input.is_action_pressed("ui_up") or Input.is_key_pressed(KEY_W):
		dir.y -= 1.0

	if dir == Vector2.ZERO and joystick != null:
		dir = joystick.output_vector

	if dir.length() > 1.0:
		dir = dir.normalized()

	var facing: String = _last_facing
	if dir.length() > 0.05:
		if abs(dir.x) >= abs(dir.y):
			facing = "right" if dir.x > 0.0 else "left"
		else:
			facing = "down" if dir.y > 0.0 else "up"
		_last_facing = facing

	var sprint: bool = Input.is_key_pressed(KEY_SHIFT)
	_send_timer += delta
	var changed: bool = dir.distance_to(_last_sent_dir) > 0.01

	if changed or (dir != Vector2.ZERO and _send_timer >= SEND_INTERVAL):
		_send_timer = 0.0
		_last_sent_dir = dir
		network_client.send_move(dir.x, dir.y, facing, sprint)


func _on_hotbar_slot(slot_idx: int) -> void:
	match slot_idx:
		0: _trigger_attack("basic_slash")
		1: _trigger_attack("fireball")
		2: _append_system_log("Su dung Binh Mau Nho (+45 HP)")
		3: _append_system_log("Su dung Binh Mana (+35 MP)")
		_: _append_system_log("Kich hoat o phim tat [%d]" % (slot_idx + 1))


func _on_quick_menu(action_name: String) -> void:
	if action_name == "inventory":
		inventory_panel.visible = not inventory_panel.visible
		inventory_panel.queue_redraw()
	elif action_name == "npc":
		_toggle_nearest_npc_chat()


func _on_inventory_item_used(item: Dictionary) -> void:
	_append_system_log("Da dung: %s" % str(item.get("name", "Vat pham")))


func _on_link_item_to_chat(item: Dictionary) -> void:
	var plus: int = int(item.get("plus", 0))
	var tag: String = "[%s%s]" % [str(item.get("name", "Vat pham")), " +%d" % plus if plus > 0 else ""]
	chat_log.append_text("[color=#fde047][Khoe do][/color] Ban da gan %s len kenh chat!\n" % tag)


func _trigger_attack(skill_id: String) -> void:
	var aim := Vector2.DOWN
	match _last_facing:
		"right": aim = Vector2.RIGHT
		"left": aim = Vector2.LEFT
		"up": aim = Vector2.UP
	network_client.send_attack(skill_id, null, aim.x, aim.y)


func _toggle_nearest_npc_chat() -> void:
	_chat_collapsed = false
	chat_log.visible = true
	var my_pos: Vector2 = _get_my_pos()
	var nearest_id: String = ""
	var best_dist: float = 96.0
	for nid in _npcs.keys():
		var d: float = my_pos.distance_to(_npcs[nid]["pos"])
		if d < best_dist:
			best_dist = d
			nearest_id = str(nid)
	if nearest_id.is_empty() and not _npcs.is_empty():
		nearest_id = str(_npcs.keys()[0])
	if not nearest_id.is_empty():
		_active_npc_id = nearest_id
		chat_title.text = "NPC: %s" % str(_npcs[nearest_id]["name"])
	chat_panel.visible = true
	chat_input.grab_focus()


func _on_send_chat_pressed() -> void:
	var msg: String = chat_input.text.strip_edges()
	if msg.is_empty():
		return
	chat_input.text = ""
	chat_log.append_text("[color=#93c5fd]Ban:[/color] %s\n" % msg)
	network_client.send_npc_chat(_active_npc_id, msg)


func _on_chat_input_submitted(_text: String) -> void:
	_on_send_chat_pressed()


func _on_close_chat_pressed() -> void:
	_chat_collapsed = not _chat_collapsed
	chat_log.visible = not _chat_collapsed
	chat_input.release_focus()


func _on_tab_pressed(tab_name: String) -> void:
	_chat_tab = tab_name
	_append_system_log("Chuyen kenh: %s" % tab_name)


func _append_system_log(text: String) -> void:
	if chat_log != null:
		chat_log.append_text("[color=#d49b35][HT][/color] %s\n" % text)


func _get_my_pos() -> Vector2:
	var my_id: String = network_client.my_player_id
	if _players.has(my_id):
		return _players[my_id]["pos"]
	return camera.position


func _check_danger_vignette() -> void:
	if not inventory_panel.visible:
		return
	var my_pos: Vector2 = _get_my_pos()
	for mid in _monsters.keys():
		var m_pos: Vector2 = _monsters[mid]["pos"]
		if my_pos.distance_to(m_pos) < 48.0:
			inventory_panel.trigger_danger_vignette()
			return


func _interpolate_entities(delta: float) -> void:
	var my_id: String = network_client.my_player_id
	for pid in _players.keys():
		var p: Dictionary = _players[pid]
		p["pos"] = (p["pos"] as Vector2).lerp(p["target_pos"] as Vector2, minf(1.0, delta * 15.0))
		if str(pid) == my_id:
			camera.position = p["pos"]
	for mid in _monsters.keys():
		var m: Dictionary = _monsters[mid]
		m["pos"] = (m["pos"] as Vector2).lerp(m["target_pos"] as Vector2, minf(1.0, delta * 15.0))


func _update_floating_texts(delta: float) -> void:
	for i in range(_floating_texts.size() - 1, -1, -1):
		var item: Dictionary = _floating_texts[i]
		item["ttl"] = float(item["ttl"]) - delta
		item["pos"] = (item["pos"] as Vector2) + Vector2(0, -14.0 * delta)
		if float(item["ttl"]) <= 0.0:
			_floating_texts.remove_at(i)


func _on_connected() -> void:
	_append_system_log("Da ket noi WebSocket, dang xac thuc...")


func _on_welcome(player_id: String, map_id: String, spawn_pos: Vector2) -> void:
	camera.position = spawn_pos
	_append_system_log("Vao the gioi %s (%s)" % [map_id, player_id])


func _on_disconnected(code: int) -> void:
	_append_system_log("Mat ket noi server (code=%d)" % code)


func _on_world_state(players: Array, monsters: Array, npcs: Array) -> void:
	_sync_entity_dict(_players, players, false)
	_sync_entity_dict(_monsters, monsters, true)
	for n_data in npcs:
		var nid: String = str(n_data.get("id", ""))
		if nid.is_empty():
			continue
		_npcs[nid] = {
			"name": str(n_data.get("name", nid)),
			"pos": Vector2(float(n_data.get("x", 0.0)), float(n_data.get("y", 0.0))),
			"mood": str(n_data.get("mood", "NEUTRAL")),
		}

	var my_id: String = network_client.my_player_id
	if _players.has(my_id):
		var me: Dictionary = _players[my_id]
		hud_overlay.player_name = str(me["name"])
		hud_overlay.hp = int(me["hp"])
		hud_overlay.max_hp = int(me["maxHp"])

	# Nearest monster as Target Lock Frame
	var my_pos: Vector2 = _get_my_pos()
	var nearest_m: Dictionary = {}
	var best_d: float = 180.0
	for mid in _monsters.keys():
		var m: Dictionary = _monsters[mid]
		var d: float = my_pos.distance_to(m["pos"])
		if d < best_d:
			best_d = d
			nearest_m = m
	hud_overlay.target_info = nearest_m
	hud_overlay.queue_redraw()
	minimap.update_entities(_players, _monsters, _npcs, my_id)


func _sync_entity_dict(dict: Dictionary, incoming: Array, is_monster: bool) -> void:
	var seen: Dictionary = {}
	for data in incoming:
		var eid: String = str(data.get("id", ""))
		if eid.is_empty():
			continue
		seen[eid] = true
		var target := Vector2(float(data.get("x", 0.0)), float(data.get("y", 0.0)))
		if not dict.has(eid):
			dict[eid] = {
				"name": str(data.get("speciesId" if is_monster else "name", eid)),
				"pos": target,
				"target_pos": target,
				"facing": str(data.get("facing", "down")),
				"hp": int(data.get("hp", 100)),
				"maxHp": int(data.get("maxHp", 100)),
				"aiState": str(data.get("aiState", "IDLE")),
			}
		else:
			var entry: Dictionary = dict[eid]
			entry["target_pos"] = target
			entry["facing"] = str(data.get("facing", "down"))
			entry["hp"] = int(data.get("hp", 100))
			entry["maxHp"] = int(data.get("maxHp", 100))
			if is_monster:
				entry["aiState"] = str(data.get("aiState", "IDLE"))

	for eid in dict.keys():
		if not seen.has(eid):
			dict.erase(eid)


func _on_combat_event(event: Dictionary) -> void:
	var hit_pos := Vector2(float(event.get("hitX", 0.0)), float(event.get("hitY", 0.0)))
	var dmg: int = int(event.get("damage", 0))
	var is_crit: bool = bool(event.get("isCrit", false))
	if str(event.get("targetId", "")) == network_client.my_player_id:
		inventory_panel.trigger_danger_vignette()
	_floating_texts.append({
		"pos": hit_pos + Vector2(-4, -18),
		"text": ("CRIT -%d!" if is_crit else "-%d") % dmg,
		"color": Color("#fde047") if is_crit else Color("#f87171"),
		"ttl": 0.9,
	})


func _on_entity_death(event: Dictionary) -> void:
	var eid: String = str(event.get("entityId", ""))
	var exp_gained: int = int(event.get("expGained", 0))
	hud_overlay.exp_val = (hud_overlay.exp_val + exp_gained) % hud_overlay.exp_max
	hud_overlay.slime_kills += 1
	hud_overlay.queue_redraw()

	var drops: Array = event.get("drops", [])
	for d in drops:
		inventory_panel.add_loot_item(str(d.get("itemId", "slime_gel")), int(d.get("qty", 1)))
		_append_system_log("Nhat duoc: %s (+%d EXP)" % [str(d.get("itemId", "")), exp_gained])

	if _monsters.has(eid):
		_floating_texts.append({
			"pos": (_monsters[eid]["pos"] as Vector2) + Vector2(-12, -24),
			"text": "+%d EXP" % exp_gained,
			"color": Color("#4ade80"),
			"ttl": 1.2,
		})
		_monsters.erase(eid)


func _on_npc_typing(npc_id: String, is_typing: bool) -> void:
	if is_typing and npc_id == _active_npc_id:
		chat_log.append_text("[color=#9ca3af]<i>%s dang suy nghi...</i>[/color]\n" % npc_id)


func _on_npc_reply(reply: Dictionary) -> void:
	var npc_id: String = str(reply.get("npcId", _active_npc_id))
	var text: String = str(reply.get("replyText", ""))
	var mood: String = str(reply.get("mood", "NEUTRAL"))
	var trust: int = int(reply.get("newTrustScore", 0))
	chat_log.append_text("[color=#fcd34d]%s [%s | Trust %d]:[/color] %s\n" % [npc_id, mood, trust, text])


func _draw_sprite_frame(sheet_key: String, pos: Vector2, facing: String, is_moving: bool, fallback_color: Color) -> void:
	draw_rect(Rect2(pos.x - 6, pos.y + 4, 12, 4), Color(0, 0, 0, 0.45), true)
	var anim_key: String = "%s_%s" % [sheet_key, "run" if is_moving else "idle"]
	if not _textures.has(anim_key):
		anim_key = "%s_idle" % sheet_key
	if _textures.has(anim_key):
		var frames: Array = _textures[anim_key]
		var idx: int = int(_anim_time * 8.0) % frames.size()
		var tex: Texture2D = frames[idx]
		var tex_size: Vector2 = tex.get_size()
		var flip_x: bool = (facing == "left")
		var draw_w: float = -tex_size.x if flip_x else tex_size.x
		var dst := Rect2(pos.x - tex_size.x * 0.5 + (tex_size.x if flip_x else 0.0), pos.y - tex_size.y + 7.0, draw_w, tex_size.y)
		draw_texture_rect(tex, dst, false)
		if sheet_key == "bladeborn" and _textures.has("hero_weapon"):
			var wtex: Texture2D = _textures["hero_weapon"]
			var wx: float = pos.x - 12.0 if flip_x else pos.x + 5.0
			draw_texture_rect(wtex, Rect2(wx, pos.y - 12.0, wtex.get_width(), wtex.get_height()), false)
	else:
		draw_rect(Rect2(pos.x - 6, pos.y - 6, 12, 12), fallback_color, true)


func _draw() -> void:
	for nid in _npcs.keys():
		var n: Dictionary = _npcs[nid]
		var pos: Vector2 = n["pos"]
		var npc_key: String = "blacksmith_kael" if str(nid) == "blacksmith_kael" else "elder_rowan"
		_draw_sprite_frame(npc_key, pos, "down", false, Color("#d97706"))
		draw_string(ThemeDB.fallback_font, Vector2(pos.x - 20, pos.y - 20), str(n["name"]), HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color("#fde68a"))

	for mid in _monsters.keys():
		var m: Dictionary = _monsters[mid]
		var pos: Vector2 = m["pos"]
		var species: String = str(m["name"])
		var is_slime: bool = species.contains("slime")
		var sheet_key: String = "slime_green" if is_slime else "goblin_scout"
		var fallback: Color = Color("#22c55e") if is_slime else Color("#a855f7")
		_draw_sprite_frame(sheet_key, pos, str(m["facing"]), str(m["aiState"]) != "IDLE", fallback)
		var hp_ratio: float = clampf(float(m["hp"]) / maxf(1.0, float(m["maxHp"])), 0.0, 1.0)
		draw_rect(Rect2(pos.x - 8, pos.y - 14, 16, 2), Color("#1f2937"), true)
		draw_rect(Rect2(pos.x - 8, pos.y - 14, 16.0 * hp_ratio, 2), Color("#ef4444"), true)
		draw_string(ThemeDB.fallback_font, Vector2(pos.x - 18, pos.y - 17), "%s [%s]" % [species, m["aiState"]], HORIZONTAL_ALIGNMENT_LEFT, -1, 6, Color("#fca5a5"))

	var my_id: String = network_client.my_player_id
	for pid in _players.keys():
		var p: Dictionary = _players[pid]
		var pos: Vector2 = p["pos"]
		var is_me: bool = (str(pid) == my_id)
		var is_moving: bool = (pos.distance_to(p["target_pos"]) > 0.5) or (is_me and _last_sent_dir != Vector2.ZERO)
		_draw_sprite_frame("bladeborn", pos, str(p["facing"]), is_moving, Color("#3b82f6") if is_me else Color("#ef4444"))
		var hp_ratio: float = clampf(float(p["hp"]) / maxf(1.0, float(p["maxHp"])), 0.0, 1.0)
		draw_rect(Rect2(pos.x - 8, pos.y - 16, 16, 2), Color("#1f2937"), true)
		draw_rect(Rect2(pos.x - 8, pos.y - 16, 16.0 * hp_ratio, 2), Color("#22c55e"), true)
		draw_string(ThemeDB.fallback_font, Vector2(pos.x - 16, pos.y - 19), str(p["name"]), HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color.WHITE)

	for ft in _floating_texts:
		draw_string(ThemeDB.fallback_font, ft["pos"], str(ft["text"]), HORIZONTAL_ALIGNMENT_LEFT, -1, 8, ft["color"])
