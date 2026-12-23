extends Node2D

## Renders a rich 16-bit Dungeon Quest map using 0x72_DungeonTilesetII_v1.6 tiles and props.

const TILE_SIZE: int = 16
const MAP_COLS: int = 40
const MAP_ROWS: int = 30
const BASE_PATH: String = "res://assets/dungeon_quest/frames/"

# Matches WorldMap.java OBSTACLES
const OBSTACLES: Array[Rect2] = [
	Rect2(5 * TILE_SIZE, 3 * TILE_SIZE, 2 * TILE_SIZE, 2 * TILE_SIZE),
	Rect2(14 * TILE_SIZE, 3 * TILE_SIZE, 2 * TILE_SIZE, 2 * TILE_SIZE),
	Rect2(16 * TILE_SIZE, 12 * TILE_SIZE, 2 * TILE_SIZE, 2 * TILE_SIZE),
	Rect2(24 * TILE_SIZE, 8 * TILE_SIZE, 2 * TILE_SIZE, 3 * TILE_SIZE),
]

var _floor_tiles: Array[Texture2D] = []
var _wall_mid: Texture2D = null
var _column_tex: Texture2D = null
var _crate_tex: Texture2D = null
var _chest_tex: Texture2D = null
var _skull_tex: Texture2D = null


func _ready() -> void:
	for i in range(1, 9):
		var p: String = "%sfloor_%d.png" % [BASE_PATH, i]
		if ResourceLoader.exists(p):
			_floor_tiles.append(load(p))
	_wall_mid = _load_tex("wall_mid.png")
	_column_tex = _load_tex("column.png")
	_crate_tex = _load_tex("crate.png")
	_chest_tex = _load_tex("chest_full_open_anim_f0.png")
	_skull_tex = _load_tex("skull.png")
	queue_redraw()


func _load_tex(fname: String) -> Texture2D:
	var p: String = BASE_PATH + fname
	if ResourceLoader.exists(p):
		return load(p)
	return null


func _draw() -> void:
	# Background stone floor
	for row in range(MAP_ROWS):
		for col in range(MAP_COLS):
			var rect := Rect2(col * TILE_SIZE, row * TILE_SIZE, TILE_SIZE, TILE_SIZE)
			if not _floor_tiles.is_empty():
				var h: int = ((row * 73856093) ^ (col * 19349663)) & 0x7FFFFFFF
				var tile_idx: int = 0 if (h % 5 != 0) else (h % _floor_tiles.size())
				draw_texture_rect(_floor_tiles[tile_idx], rect, false)
			else:
				draw_rect(rect, Color("#292524"), true)

	# Stone wall top/bottom border
	if _wall_mid != null:
		for col in range(MAP_COLS):
			draw_texture_rect(_wall_mid, Rect2(col * TILE_SIZE, 0, TILE_SIZE, TILE_SIZE), false)
			draw_texture_rect(_wall_mid, Rect2(col * TILE_SIZE, (MAP_ROWS - 1) * TILE_SIZE, TILE_SIZE, TILE_SIZE), false)

	# Decorative dungeon props (skulls & chest near spawn)
	if _chest_tex != null:
		draw_texture_rect(_chest_tex, Rect2(10 * TILE_SIZE, 6 * TILE_SIZE, 16, 16), false)
	if _skull_tex != null:
		draw_texture_rect(_skull_tex, Rect2(18 * TILE_SIZE, 9 * TILE_SIZE, 16, 16), false)
		draw_texture_rect(_skull_tex, Rect2(22 * TILE_SIZE, 15 * TILE_SIZE, 16, 16), false)

	# Solid obstacles matching WorldMap.java
	for i in range(OBSTACLES.size()):
		var obs: Rect2 = OBSTACLES[i]
		if i < 2 and _crate_tex != null:
			for x in range(int(obs.position.x), int(obs.end.x), TILE_SIZE):
				for y in range(int(obs.position.y), int(obs.end.y), TILE_SIZE):
					draw_texture_rect(_crate_tex, Rect2(x, y, TILE_SIZE, TILE_SIZE), false)
		elif _column_tex != null:
			draw_texture_rect(_column_tex, obs, false)
		else:
			draw_rect(obs, Color("#4b5563"), true)
