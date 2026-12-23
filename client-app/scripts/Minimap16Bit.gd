extends Control

## Top-right 16-bit Minimap (88x66 px) showing 640x480 world entities & obstacles.

const MAP_W: float = 640.0
const MAP_H: float = 480.0
const MINI_W: float = 88.0
const MINI_H: float = 66.0

const OBSTACLES: Array[Rect2] = [
	Rect2(80, 48, 32, 32),
	Rect2(224, 48, 32, 32),
	Rect2(256, 192, 32, 32),
	Rect2(384, 128, 32, 48),
]

var players: Dictionary = {}
var monsters: Dictionary = {}
var npcs: Dictionary = {}
var my_player_id: String = ""


func _ready() -> void:
	custom_minimum_size = Vector2(MINI_W, MINI_H)
	size = Vector2(MINI_W, MINI_H)


func update_entities(p: Dictionary, m: Dictionary, n: Dictionary, my_id: String) -> void:
	players = p
	monsters = m
	npcs = n
	my_player_id = my_id
	queue_redraw()


func _to_mini(world_pos: Vector2) -> Vector2:
	return Vector2((world_pos.x / MAP_W) * MINI_W, (world_pos.y / MAP_H) * MINI_H)


func _draw() -> void:
	var rect := Rect2(Vector2.ZERO, Vector2(MINI_W, MINI_H))
	draw_rect(rect, Color("#110f0ed9"), true)
	draw_line(Vector2.ZERO, Vector2(MINI_W, 0), Color("#4a423b"), 1.0)
	draw_line(Vector2.ZERO, Vector2(0, MINI_H), Color("#4a423b"), 1.0)
	draw_line(Vector2(0, MINI_H), Vector2(MINI_W, MINI_H), Color("#0a0908"), 1.0)
	draw_line(Vector2(MINI_W, 0), Vector2(MINI_W, MINI_H), Color("#0a0908"), 1.0)

	for obs in OBSTACLES:
		var m_pos: Vector2 = _to_mini(obs.position)
		var m_size: Vector2 = Vector2((obs.size.x / MAP_W) * MINI_W, (obs.size.y / MAP_H) * MINI_H)
		draw_rect(Rect2(m_pos, m_size), Color("#4b5563"), true)

	for nid in npcs.keys():
		var np: Vector2 = _to_mini(npcs[nid]["pos"])
		draw_rect(Rect2(np - Vector2(1, 1), Vector2(3, 3)), Color("#d49b35"), true)

	for mid in monsters.keys():
		var mp: Vector2 = _to_mini(monsters[mid]["pos"])
		draw_rect(Rect2(mp - Vector2(1, 1), Vector2(2, 2)), Color("#ef4444"), true)

	for pid in players.keys():
		var pp: Vector2 = _to_mini(players[pid]["pos"])
		var col: Color = Color("#60a5fa") if str(pid) == my_player_id else Color("#f87171")
		draw_rect(Rect2(pp - Vector2(1.5, 1.5), Vector2(3, 3)), col, true)
