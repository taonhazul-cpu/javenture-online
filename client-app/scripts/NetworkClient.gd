extends Node

## WebSocket client connecting Godot 4 to the Netty Java server.
## Conforms to docs/NETWORK_PROTOCOL.md.

signal connected_to_server
signal welcome_received(player_id: String, map_id: String, spawn_pos: Vector2)
signal world_state_received(players: Array, monsters: Array, npcs: Array)
signal combat_event_received(event: Dictionary)
signal entity_death_received(event: Dictionary)
signal npc_typing_received(npc_id: String, is_typing: bool)
signal npc_reply_received(reply: Dictionary)
signal disconnected_from_server(code: int)

@export var server_url: String = "ws://localhost:8080/ws"
@export var username: String = "hero01"
@export var class_id: String = "Bladeborn"

var _socket: WebSocketPeer = WebSocketPeer.new()
var _auth_sent: bool = false
var _seq: int = 0
var _was_open: bool = false
var my_player_id: String = ""


func _ready() -> void:
	connect_to_server()


func connect_to_server() -> void:
	_auth_sent = false
	_was_open = false
	my_player_id = ""
	var err := _socket.connect_to_url(server_url)
	if err != OK:
		push_error("Failed to connect to %s (err=%d)" % [server_url, err])


func _process(_delta: float) -> void:
	_socket.poll()
	var state := _socket.get_ready_state()

	if state == WebSocketPeer.STATE_OPEN:
		if not _was_open:
			_was_open = true
			connected_to_server.emit()
		if not _auth_sent:
			_send_auth()
			_auth_sent = true

		while _socket.get_available_packet_count() > 0:
			var raw := _socket.get_packet().get_string_from_utf8()
			_handle_message(raw)
	elif state == WebSocketPeer.STATE_CLOSED and _was_open:
		_was_open = false
		var code := _socket.get_close_code()
		disconnected_from_server.emit(code)


func is_ws_open() -> bool:
	return _socket.get_ready_state() == WebSocketPeer.STATE_OPEN


func send_move(dx: float, dy: float, facing: String, sprint: bool = false) -> void:
	if not is_ws_open() or my_player_id.is_empty():
		return
	send_json("C2S_MOVE", {
		"dx": dx,
		"dy": dy,
		"facing": facing,
		"sprint": sprint,
	})


func send_attack(skill_id: String, target_id: Variant, dir_x: float, dir_y: float) -> void:
	if not is_ws_open() or my_player_id.is_empty():
		return
	send_json("C2S_ATTACK", {
		"skillId": skill_id,
		"targetId": target_id,
		"dirX": dir_x,
		"dirY": dir_y,
	})


func send_npc_chat(npc_id: String, message: String) -> void:
	if not is_ws_open() or my_player_id.is_empty():
		return
	send_json("C2S_NPC_CHAT", {
		"npcId": npc_id,
		"message": message,
	})


func send_json(event_type: String, payload: Dictionary) -> void:
	_seq += 1
	var msg := {
		"type": event_type,
		"seq": _seq,
		"ts": int(Time.get_unix_time_from_system() * 1000.0),
		"payload": payload,
	}
	_socket.send_text(JSON.stringify(msg))


func _send_auth() -> void:
	var unique_name := "%s_%d" % [username, randi() % 1000]
	send_json("C2S_AUTH", {
		"username": unique_name,
		"token": "dev-token",
		"classId": class_id,
	})


func _handle_message(raw: String) -> void:
	var parsed = JSON.parse_string(raw)
	if typeof(parsed) != TYPE_DICTIONARY:
		push_warning("Invalid JSON from server: %s" % raw)
		return

	var msg_type: String = parsed.get("type", "")
	var payload: Dictionary = parsed.get("payload", {})

	match msg_type:
		"S2C_WELCOME":
			my_player_id = str(payload.get("playerId", ""))
			var spawn := Vector2(
				float(payload.get("spawnX", 160.0)),
				float(payload.get("spawnY", 128.0))
			)
			welcome_received.emit(my_player_id, str(payload.get("mapId", "")), spawn)
		"S2C_WORLD_STATE":
			world_state_received.emit(
				payload.get("players", []),
				payload.get("monsters", []),
				payload.get("npcs", [])
			)
		"S2C_COMBAT_EVENT":
			combat_event_received.emit(payload)
		"S2C_ENTITY_DEATH":
			entity_death_received.emit(payload)
		"S2C_NPC_TYPING":
			npc_typing_received.emit(str(payload.get("npcId", "")), bool(payload.get("isTyping", true)))
		"S2C_NPC_REPLY":
			npc_reply_received.emit(payload)
		"S2C_ERROR":
			push_warning("[Server Error] %s: %s" % [payload.get("code", ""), payload.get("message", "")])
