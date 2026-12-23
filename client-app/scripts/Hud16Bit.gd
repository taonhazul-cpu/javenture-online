extends Control

## Draws 16-bit Dark Fantasy HUD:
## - Top-Left: Player HP/MP/Buffs & Locked Target Frame
## - Bottom-Center (32px): Fixed Hotbar 1-8 + EXP bar (stays on top of Inventory)
## - Right-Edge: Collapsible Quest Tracker

signal hotbar_triggered(slot_index: int)
signal quick_menu_pressed(action_name: String)

const COL_BASE := Color("#1e1b18e6")
const COL_SLOT := Color("#110f0e")
const COL_BEVEL_LIGHT := Color("#4a423b")
const COL_BEVEL_DARK := Color("#0a0908")
const COL_TEXT := Color("#e7e5e4")

var player_name: String = "Hero"
var player_level: int = 1
var hp: int = 156
var max_hp: int = 156
var mp: int = 55
var max_mp: int = 55
var exp_val: int = 0
var exp_max: int = 100
var target_info: Dictionary = {} # { name, hp, maxHp, aiState }
var quest_visible: bool = true
var slime_kills: int = 0
var gold: int = 250
var gems: int = 15

var hotbar_items: Array[Dictionary] = [
	{"key": "1", "label": "Chem", "color": Color("#dc2626"), "icon": "weapon_knight_sword.png"},
	{"key": "2", "label": "CauLua", "color": Color("#ea580c"), "icon": "weapon_red_magic_staff.png"},
	{"key": "3", "label": "Mau", "color": Color("#b91c1c"), "icon": "flask_big_red.png"},
	{"key": "4", "label": "Mana", "color": Color("#2563eb"), "icon": "flask_big_blue.png"},
	{"key": "5", "label": "Luot", "color": Color("#52945b"), "icon": "flask_big_green.png"},
	{"key": "6", "label": "Khien", "color": Color("#4b7ba6"), "icon": "weapon_waraxe.png"},
	{"key": "7", "label": "Buff", "color": Color("#8a539c"), "icon": "weapon_green_magic_staff.png"},
	{"key": "8", "label": "VeLang", "color": Color("#d49b35"), "icon": "coin_anim_f0.png"},
]

var _icon_cache: Dictionary = {}


func _ready() -> void:
	size = Vector2(640, 360)
	mouse_filter = Control.MOUSE_FILTER_PASS
	for h in hotbar_items:
		var p: String = "res://assets/dungeon_quest/frames/" + str(h["icon"])
		if ResourceLoader.exists(p):
			_icon_cache[str(h["icon"])] = load(p)


func _gui_input(event: InputEvent) -> void:
	if event is InputEventMouseButton and event.pressed and event.button_index == MOUSE_BUTTON_LEFT:
		var mb: InputEventMouseButton = event
		var pos: Vector2 = mb.position
		# Hotbar 1-8 click
		var hb_start := Vector2(216, 330)
		for i in range(8):
			var r := Rect2(hb_start + Vector2(i * 26, 0), Vector2(24, 24))
			if r.has_point(pos):
				hotbar_triggered.emit(i)
				accept_event()
				return
		# Quick menu buttons top-right (below minimap)
		var btns: Array[String] = ["inventory", "npc", "quest"]
		for bi in range(btns.size()):
			var br := Rect2(Vector2(544 + bi * 30, 88), Vector2(28, 16))
			if br.has_point(pos):
				if btns[bi] == "quest":
					quest_visible = not quest_visible
					queue_redraw()
				else:
					quick_menu_pressed.emit(btns[bi])
				accept_event()
				return


func _draw() -> void:
	# 1. Top-Left: Player Status Frame (156x46)
	var tl := Rect2(6, 6, 156, 46)
	_draw_bevel_box(tl, COL_BASE)
	draw_string(ThemeDB.fallback_font, Vector2(12, 18), "Lv.%d %s" % [player_level, player_name], HORIZONTAL_ALIGNMENT_LEFT, -1, 8, Color("#d49b35"))

	# HP Bar
	var hp_ratio: float = clampf(float(hp) / maxf(1.0, float(max_hp)), 0.0, 1.0)
	draw_rect(Rect2(12, 22, 142, 8), COL_SLOT, true)
	draw_rect(Rect2(12, 22, 142.0 * hp_ratio, 8), Color("#b91c1c"), true)
	draw_string(ThemeDB.fallback_font, Vector2(15, 29), "HP %d/%d" % [hp, max_hp], HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color.WHITE)

	# MP Bar
	var mp_ratio: float = clampf(float(mp) / maxf(1.0, float(max_mp)), 0.0, 1.0)
	draw_rect(Rect2(12, 32, 142, 6), COL_SLOT, true)
	draw_rect(Rect2(12, 32, 142.0 * mp_ratio, 6), Color("#2563eb"), true)

	# Buff/Debuff badges
	draw_rect(Rect2(12, 41, 8, 8), Color("#52945b"), true)
	draw_string(ThemeDB.fallback_font, Vector2(23, 48), "San sang chien dau", HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color("#a8a29e"))

	# Locked Target Frame (next to player frame)
	if not target_info.is_empty():
		var tf := Rect2(168, 6, 128, 34)
		_draw_bevel_box(tf, COL_BASE)
		draw_string(ThemeDB.fallback_font, Vector2(174, 18), "%s [%s]" % [target_info.get("name", ""), target_info.get("aiState", "")], HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color("#fca5a5"))
		var thp: float = clampf(float(target_info.get("hp", 1)) / maxf(1.0, float(target_info.get("maxHp", 1))), 0.0, 1.0)
		draw_rect(Rect2(174, 23, 116, 7), COL_SLOT, true)
		draw_rect(Rect2(174, 23, 116.0 * thp, 7), Color("#dc2626"), true)

	# 2. Top-Right Header & Currency (Gold/Gem + Area + 3 buttons)
	var cur_box := Rect2(448, 6, 92, 16)
	_draw_bevel_box(cur_box, COL_BASE)
	draw_string(ThemeDB.fallback_font, Vector2(453, 17), "G:%d  Gem:%d" % [gold, gems], HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color("#d49b35"))

	var tr_info := Rect2(544, 74, 88, 12)
	draw_rect(tr_info, COL_BASE, true)
	draw_string(ThemeDB.fallback_font, Vector2(547, 83), "Oakhaven", HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color("#d49b35"))

	var btn_labels: Array[String] = ["[I]Tui", "[E]NPC", "[Q]NV"]
	for bi in range(btn_labels.size()):
		var br := Rect2(544 + bi * 30, 88, 28, 16)
		_draw_bevel_box(br, COL_BASE)
		draw_string(ThemeDB.fallback_font, br.position + Vector2(2, 11), btn_labels[bi], HORIZONTAL_ALIGNMENT_LEFT, -1, 7, COL_TEXT)

	# 3. Right-Edge: Collapsible Quest Tracker
	if quest_visible:
		var qr := Rect2(514, 110, 118, 44)
		_draw_bevel_box(qr, COL_BASE)
		draw_string(ThemeDB.fallback_font, Vector2(520, 122), "NHIEM VU HIEN TAI", HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color("#d49b35"))
		draw_string(ThemeDB.fallback_font, Vector2(520, 134), "Rung Whisperwood:", HORIZONTAL_ALIGNMENT_LEFT, -1, 7, COL_TEXT)
		draw_string(ThemeDB.fallback_font, Vector2(520, 146), "- Ha Quai: %d/3" % mini(3, slime_kills), HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color("#52945b") if slime_kills >= 3 else Color("#a8a29e"))

	# 4. Bottom-Center (32px): Fixed Hotbar 1-8 + EXP Bar
	var hb_bg := Rect2(212, 328, 214, 30)
	_draw_bevel_box(hb_bg, COL_BASE)
	for i in range(8):
		var slot_rect := Rect2(216 + i * 26, 330, 24, 24)
		draw_rect(slot_rect, COL_SLOT, true)
		draw_line(slot_rect.position, slot_rect.position + Vector2(24, 0), COL_BEVEL_DARK, 1.0)
		draw_line(slot_rect.position, slot_rect.position + Vector2(0, 24), COL_BEVEL_DARK, 1.0)
		draw_line(slot_rect.position + Vector2(0, 24), slot_rect.position + Vector2(24, 24), COL_BEVEL_LIGHT, 1.0)
		draw_line(slot_rect.position + Vector2(24, 0), slot_rect.position + Vector2(24, 24), COL_BEVEL_LIGHT, 1.0)

		var hitem: Dictionary = hotbar_items[i]
		var icon_key: String = str(hitem.get("icon", ""))
		if _icon_cache.has(icon_key):
			draw_texture_rect(_icon_cache[icon_key], Rect2(slot_rect.position + Vector2(4, 4), Vector2(16, 16)), false)
		else:
			draw_rect(Rect2(slot_rect.position + Vector2(4, 4), Vector2(16, 16)), hitem["color"], true)
		draw_string(ThemeDB.fallback_font, slot_rect.position + Vector2(2, 9), str(hitem["key"]), HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color.WHITE)

	# EXP Bar at very bottom
	var exp_ratio: float = clampf(float(exp_val) / maxf(1.0, float(exp_max)), 0.0, 1.0)
	draw_rect(Rect2(214, 355, 210, 3), COL_SLOT, true)
	draw_rect(Rect2(214, 355, 210.0 * exp_ratio, 3), Color("#d49b35"), true)


func _draw_bevel_box(rect: Rect2, fill: Color) -> void:
	draw_rect(rect, fill, true)
	draw_line(rect.position, rect.position + Vector2(rect.size.x, 0), COL_BEVEL_LIGHT, 1.0)
	draw_line(rect.position, rect.position + Vector2(0, rect.size.y), COL_BEVEL_LIGHT, 1.0)
	draw_line(rect.position + Vector2(0, rect.size.y), rect.position + rect.size, COL_BEVEL_DARK, 1.0)
	draw_line(rect.position + Vector2(rect.size.x, 0), rect.position + rect.size, COL_BEVEL_DARK, 1.0)
