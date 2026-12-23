extends Control

## 16-bit Dark Fantasy MMO Inventory (480x232 centered on 640x360):
## - Left: Paper Doll (symmetrical 8 slots + Gear Score + 3-letter stats)
## - Center: Bag Grid (6x5) with Category Tabs, Auto-Sort, Weight bar, Corner Badges & 4-corner cursor
## - Right: Fixed Inspector (32x32 icon, ▲/▼ Stat Comparison, [Link Chat] button)

signal item_used(item: Dictionary)
signal equipment_changed(equipped: Dictionary)
signal link_item_to_chat(item: Dictionary)

const PANEL_W: int = 480
const PANEL_H: int = 232
const SLOT_SIZE: int = 24
const SLOT_GAP: int = 2
const BAG_COLS: int = 6
const BAG_ROWS: int = 5
const MAX_WEIGHT: float = 100.0

const COL_BASE := Color("#1e1b18eb")
const COL_SLOT := Color("#110f0e")
const COL_BEVEL_LIGHT := Color("#4a423b")
const COL_BEVEL_DARK := Color("#0a0908")
const COL_TEXT := Color("#e7e5e4")
const COL_MUTED := Color("#a8a29e")

const RARITY_ORDER := {"legendary": 5, "epic": 4, "rare": 3, "uncommon": 2, "common": 1}
const RARITY_COLORS := {
	"common": Color("#9ca3af"),
	"uncommon": Color("#52945b"),
	"rare": Color("#4b7ba6"),
	"epic": Color("#8a539c"),
	"legendary": Color("#d49b35"),
}

const EQUIP_SLOT_NAMES: Array[String] = [
	"helm", "armor", "weapon", "shield", "boots", "ring", "amulet", "cape"
]

const TABS: Array[Dictionary] = [
	{"id": "all", "label": "Tat"},
	{"id": "equip", "label": "Do"},
	{"id": "consumable", "label": "Thuoc"},
	{"id": "material", "label": "NL"},
]

var bag_items: Array[Dictionary] = []
var equipped: Dictionary = {}
var selected_item: Dictionary = {}
var selected_visible_idx: int = 0
var active_tab: String = "all"
var danger_flash_alpha: float = 0.0
var player_stats: Dictionary = {"atk": 31, "def": 11, "spd": 87, "crit": 7, "gs": 120}
var hero_texture: Texture2D = null
var _item_textures: Dictionary = {}


func _ready() -> void:
	size = Vector2(640, 360)
	mouse_filter = Control.MOUSE_FILTER_PASS
	_load_item_textures()
	_seed_starter_items()
	if ResourceLoader.exists("res://assets/dungeon_quest/frames/knight_m_idle_anim_f0.png"):
		hero_texture = load("res://assets/dungeon_quest/frames/knight_m_idle_anim_f0.png")
	queue_redraw()


func _load_item_textures() -> void:
	var map: Dictionary = {
		"starter_sword": "weapon_regular_sword.png",
		"iron_sword": "weapon_knight_sword.png",
		"dragon_blade": "weapon_red_gem_sword.png",
		"health_potion": "flask_big_red.png",
		"mana_potion": "flask_big_blue.png",
		"leather_boots": "crate.png",
		"arcane_ring": "coin_anim_f0.png",
		"goblin_ear": "skull.png",
		"slime_gel": "flask_big_green.png",
	}
	for k in map.keys():
		var p: String = "res://assets/dungeon_quest/frames/" + str(map[k])
		if ResourceLoader.exists(p):
			_item_textures[k] = load(p)


func _process(delta: float) -> void:
	if danger_flash_alpha > 0.0:
		danger_flash_alpha = maxf(0.0, danger_flash_alpha - delta * 2.2)
		queue_redraw()


func trigger_danger_vignette() -> void:
	if visible:
		danger_flash_alpha = 0.65
		queue_redraw()


func add_loot_item(item_id: String, qty: int = 1) -> void:
	for existing in bag_items:
		if str(existing.get("id", "")) == item_id:
			existing["qty"] = int(existing.get("qty", 1)) + qty
			queue_redraw()
			return
	if bag_items.size() >= BAG_COLS * BAG_ROWS:
		return
	bag_items.append(_make_item_template(item_id, qty))
	queue_redraw()


func _seed_starter_items() -> void:
	bag_items.clear()
	bag_items.append(_make_item_template("iron_sword", 1))
	bag_items.append(_make_item_template("dragon_blade", 1))
	bag_items.append(_make_item_template("health_potion", 3))
	bag_items.append(_make_item_template("mana_potion", 2))
	bag_items.append(_make_item_template("leather_boots", 1))
	bag_items.append(_make_item_template("arcane_ring", 1))
	bag_items.append(_make_item_template("slime_gel", 4))
	equipped["weapon"] = _make_item_template("starter_sword", 1)
	selected_visible_idx = 0
	selected_item = bag_items[0]
	_recalc_stats()


func _make_item_template(item_id: String, qty: int) -> Dictionary:
	match item_id:
		"starter_sword":
			return {"id": item_id, "name": "Kiem Tan Thu", "type": "weapon", "cat": "equip", "rarity": "common", "plus": 0, "power": 6, "weight": 2.5, "qty": qty, "color": Color("#78716c"), "lines": ["ATK +6", "Toc do: Thuong", "Do ben: 80/100"]}
		"iron_sword":
			return {"id": item_id, "name": "Kiem Sat", "type": "weapon", "cat": "equip", "rarity": "uncommon", "plus": 2, "power": 12, "weight": 3.5, "qty": qty, "color": Color("#94a3b8"), "lines": ["ATK +12", "Toc do: Nhanh", "Do ben: 95/100"]}
		"dragon_blade":
			return {"id": item_id, "name": "Huyet Kiem", "type": "weapon", "cat": "equip", "rarity": "legendary", "plus": 5, "power": 24, "weight": 4.2, "qty": qty, "color": Color("#d49b35"), "lines": ["ATK +24", "CRIT +6%", "Hut mau: 3%"]}
		"health_potion":
			return {"id": item_id, "name": "Binh Mau", "type": "consumable", "cat": "consumable", "rarity": "common", "plus": 0, "power": 45, "weight": 0.5, "qty": qty, "color": Color("#dc2626"), "lines": ["Hoi +45 HP", "Hoi chieu: 2s", "Chuot phai: Uong"]}
		"mana_potion":
			return {"id": item_id, "name": "Binh Mana", "type": "consumable", "cat": "consumable", "rarity": "common", "plus": 0, "power": 35, "weight": 0.5, "qty": qty, "color": Color("#2563eb"), "lines": ["Hoi +35 MP", "Hoi chieu: 2s", "Chuot phai: Uong"]}
		"leather_boots":
			return {"id": item_id, "name": "Ung Da Rung", "type": "boots", "cat": "equip", "rarity": "rare", "plus": 1, "power": 8, "weight": 1.8, "qty": qty, "color": Color("#78350f"), "lines": ["DEF +8", "SPD +6", "Nhe nhang"]}
		"arcane_ring":
			return {"id": item_id, "name": "Nhan Co", "type": "ring", "cat": "equip", "rarity": "epic", "plus": 3, "power": 15, "weight": 0.2, "qty": qty, "color": Color("#8a539c"), "lines": ["MATK +15", "INT +4", "Phat sang"]}
		"goblin_ear":
			return {"id": item_id, "name": "Tai Goblin", "type": "material", "cat": "material", "rarity": "uncommon", "plus": 0, "power": 0, "weight": 0.3, "qty": qty, "color": Color("#65a30d"), "lines": ["Chien loi pham", "Doi thuong Kael", "Gia: 15 Vang"]}
		_:
			return {"id": item_id, "name": "Nhot Slime", "type": "material", "cat": "material", "rarity": "common", "plus": 0, "power": 0, "weight": 0.2, "qty": qty, "color": Color("#22c55e"), "lines": ["Nguyen lieu", "Che binh mau", "Gia: 5 Vang"]}


func _filtered_items() -> Array[Dictionary]:
	if active_tab == "all":
		return bag_items
	var out: Array[Dictionary] = []
	for item in bag_items:
		if str(item.get("cat", "material")) == active_tab:
			out.append(item)
	return out


func _auto_sort_bag() -> void:
	bag_items.sort_custom(func(a: Dictionary, b: Dictionary) -> bool:
		var ra: int = int(RARITY_ORDER.get(str(a.get("rarity", "common")), 1))
		var rb: int = int(RARITY_ORDER.get(str(b.get("rarity", "common")), 1))
		if ra != rb:
			return ra > rb
		return str(a.get("name", "")) < str(b.get("name", ""))
	)
	queue_redraw()


func _recalc_stats() -> void:
	var bonus_atk: int = 0
	var bonus_def: int = 0
	var gs: int = 100
	for sname in equipped.keys():
		var eq: Dictionary = equipped[sname]
		var pwr: int = int(eq.get("power", 0))
		gs += pwr * 4 + int(eq.get("plus", 0)) * 10
		if str(eq.get("type", "")) == "weapon":
			bonus_atk += pwr
		else:
			bonus_def += pwr
	player_stats["atk"] = 20 + bonus_atk
	player_stats["def"] = 10 + bonus_def
	player_stats["gs"] = gs


func _calc_total_weight() -> float:
	var total: float = 0.0
	for item in bag_items:
		total += float(item.get("weight", 0.5)) * int(item.get("qty", 1))
	return total


func _is_upgrade(item: Dictionary) -> bool:
	var itype: String = str(item.get("type", ""))
	if not EQUIP_SLOT_NAMES.has(itype):
		return false
	if not equipped.has(itype):
		return true
	var cur: Dictionary = equipped[itype]
	return int(item.get("power", 0)) > int(cur.get("power", 0))


func _panel_origin() -> Vector2:
	return Vector2((640 - PANEL_W) * 0.5, (360 - PANEL_H) * 0.5)


func _gui_input(event: InputEvent) -> void:
	if not visible:
		return
	if event is InputEventMouseButton and event.pressed:
		var mb: InputEventMouseButton = event
		var local_pos: Vector2 = mb.position
		var origin: Vector2 = _panel_origin()
		if not Rect2(origin, Vector2(PANEL_W, PANEL_H)).has_point(local_pos):
			return
		accept_event()

		# Category Tabs + Auto-Sort button
		for ti in range(TABS.size()):
			var tr := Rect2(origin + Vector2(158 + ti * 30, 22), Vector2(28, 14))
			if tr.has_point(local_pos):
				active_tab = str(TABS[ti]["id"])
				selected_visible_idx = 0
				queue_redraw()
				return
		var sort_rect := Rect2(origin + Vector2(280, 22), Vector2(30, 14))
		if sort_rect.has_point(local_pos):
			_auto_sort_bag()
			return

		# Link to Chat button in Inspector (bottom-right of panel)
		var link_rect := Rect2(origin + Vector2(324, 198), Vector2(140, 18))
		if link_rect.has_point(local_pos) and not selected_item.is_empty():
			link_item_to_chat.emit(selected_item)
			return

		# Bag Grid (6x5)
		var visible_list: Array[Dictionary] = _filtered_items()
		var bag_origin := origin + Vector2(160, 42)
		for row in range(BAG_ROWS):
			for col in range(BAG_COLS):
				var idx: int = row * BAG_COLS + col
				var slot_rect := Rect2(
					bag_origin + Vector2(col * (SLOT_SIZE + SLOT_GAP), row * (SLOT_SIZE + SLOT_GAP)),
					Vector2(SLOT_SIZE, SLOT_SIZE)
				)
				if slot_rect.has_point(local_pos) and idx < visible_list.size():
					_handle_bag_click(visible_list[idx], idx, mb.button_index, mb.shift_pressed)
					return

		# Equipment Slots
		var eq_rects: Array[Rect2] = _get_equip_rects(origin + Vector2(8, 8))
		for i in range(EQUIP_SLOT_NAMES.size()):
			if eq_rects[i].has_point(local_pos):
				var sname: String = EQUIP_SLOT_NAMES[i]
				if equipped.has(sname):
					selected_item = equipped[sname]
					selected_visible_idx = -1
					if mb.button_index == MOUSE_BUTTON_RIGHT:
						bag_items.append(equipped[sname])
						equipped.erase(sname)
						_recalc_stats()
						equipment_changed.emit(equipped)
					queue_redraw()
				return


func _handle_bag_click(item: Dictionary, visible_idx: int, button: int, shift: bool) -> void:
	selected_visible_idx = visible_idx
	selected_item = item

	if button == MOUSE_BUTTON_RIGHT or shift:
		var item_type: String = str(item.get("type", "material"))
		var real_idx: int = bag_items.find(item)
		if item_type == "consumable" and real_idx >= 0:
			item_used.emit(item)
			var qty: int = int(item.get("qty", 1)) - 1
			if qty <= 0:
				bag_items.remove_at(real_idx)
			else:
				item["qty"] = qty
		elif EQUIP_SLOT_NAMES.has(item_type) and real_idx >= 0:
			var prev: Variant = equipped.get(item_type, null)
			equipped[item_type] = item
			bag_items.remove_at(real_idx)
			if prev != null and typeof(prev) == TYPE_DICTIONARY:
				bag_items.insert(real_idx, prev)
			_recalc_stats()
			equipment_changed.emit(equipped)
	queue_redraw()


func _get_equip_rects(col_origin: Vector2) -> Array[Rect2]:
	return [
		Rect2(col_origin + Vector2(60, 14), Vector2(SLOT_SIZE, SLOT_SIZE)),   # helm (top)
		Rect2(col_origin + Vector2(60, 108), Vector2(SLOT_SIZE, SLOT_SIZE)),  # armor (lower)
		Rect2(col_origin + Vector2(14, 58), Vector2(SLOT_SIZE, SLOT_SIZE)),   # weapon (left hand)
		Rect2(col_origin + Vector2(106, 58), Vector2(SLOT_SIZE, SLOT_SIZE)),  # shield (right hand)
		Rect2(col_origin + Vector2(14, 98), Vector2(SLOT_SIZE, SLOT_SIZE)),   # boots
		Rect2(col_origin + Vector2(106, 98), Vector2(SLOT_SIZE, SLOT_SIZE)),  # ring
		Rect2(col_origin + Vector2(14, 22), Vector2(SLOT_SIZE, SLOT_SIZE)),   # amulet
		Rect2(col_origin + Vector2(106, 22), Vector2(SLOT_SIZE, SLOT_SIZE)),  # cape
	]


func _draw() -> void:
	if not visible:
		return

	if danger_flash_alpha > 0.01:
		var vig := Color(0.85, 0.1, 0.1, danger_flash_alpha)
		draw_rect(Rect2(0, 0, 80, 360), vig, true)
		draw_rect(Rect2(560, 0, 80, 360), vig, true)
		draw_rect(Rect2(80, 0, 480, 64), vig, true)
		draw_rect(Rect2(80, 296, 480, 64), vig, true)

	var origin: Vector2 = _panel_origin()
	_draw_bevel_box(Rect2(origin, Vector2(PANEL_W, PANEL_H)), COL_BASE)

	# 1. Left Column: Paper Doll (144x216)
	var left_origin: Vector2 = origin + Vector2(8, 8)
	_draw_bevel_box(Rect2(left_origin, Vector2(144, 216)), Color("#181512cc"))
	draw_string(ThemeDB.fallback_font, left_origin + Vector2(6, 12), "TRANG BI", HORIZONTAL_ALIGNMENT_LEFT, -1, 8, COL_TEXT)

	var portrait_rect := Rect2(left_origin + Vector2(48, 42), Vector2(48, 64))
	draw_rect(portrait_rect, COL_SLOT, true)
	if hero_texture != null:
		draw_texture_rect(hero_texture, Rect2(portrait_rect.position + Vector2(8, 6), Vector2(32, 52)), false)
	draw_rect(portrait_rect, COL_BEVEL_LIGHT, false, 1.0)

	var eq_rects: Array[Rect2] = _get_equip_rects(left_origin)
	for i in range(EQUIP_SLOT_NAMES.size()):
		var sname: String = EQUIP_SLOT_NAMES[i]
		_draw_slot(eq_rects[i], equipped.get(sname, {}), false, false)

	var stat_y: float = left_origin.y + 148
	draw_string(ThemeDB.fallback_font, Vector2(left_origin.x + 8, stat_y), "ATK:%d   DEF:%d" % [player_stats["atk"], player_stats["def"]], HORIZONTAL_ALIGNMENT_LEFT, -1, 8, COL_TEXT)
	draw_string(ThemeDB.fallback_font, Vector2(left_origin.x + 8, stat_y + 13), "SPD:%d   CRIT:%d%%" % [player_stats["spd"], player_stats["crit"]], HORIZONTAL_ALIGNMENT_LEFT, -1, 8, COL_TEXT)
	draw_string(ThemeDB.fallback_font, Vector2(left_origin.x + 8, stat_y + 26), "GEAR SCORE: %d" % player_stats["gs"], HORIZONTAL_ALIGNMENT_LEFT, -1, 8, Color("#d49b35"))
	draw_string(ThemeDB.fallback_font, Vector2(left_origin.x + 8, stat_y + 42), "[I/ESC] Dong tui", HORIZONTAL_ALIGNMENT_LEFT, -1, 7, COL_MUTED)

	# 2. Center Column: Bag Tabs + Grid + Weight Bar
	draw_string(ThemeDB.fallback_font, origin + Vector2(158, 16), "TUI DO", HORIZONTAL_ALIGNMENT_LEFT, -1, 8, COL_TEXT)
	for ti in range(TABS.size()):
		var tr := Rect2(origin + Vector2(158 + ti * 30, 22), Vector2(28, 14))
		var is_tab: bool = (active_tab == str(TABS[ti]["id"]))
		_draw_bevel_box(tr, Color("#3a322c") if is_tab else COL_SLOT)
		draw_string(ThemeDB.fallback_font, tr.position + Vector2(3, 10), str(TABS[ti]["label"]), HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color("#d49b35") if is_tab else COL_TEXT)

	var sort_rect := Rect2(origin + Vector2(280, 22), Vector2(30, 14))
	_draw_bevel_box(sort_rect, Color("#2c2520"))
	draw_string(ThemeDB.fallback_font, sort_rect.position + Vector2(4, 10), "Xep", HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color("#52945b"))

	var visible_list: Array[Dictionary] = _filtered_items()
	var bag_origin: Vector2 = origin + Vector2(160, 42)
	for row in range(BAG_ROWS):
		for col in range(BAG_COLS):
			var idx: int = row * BAG_COLS + col
			var slot_rect := Rect2(
				bag_origin + Vector2(col * (SLOT_SIZE + SLOT_GAP), row * (SLOT_SIZE + SLOT_GAP)),
				Vector2(SLOT_SIZE, SLOT_SIZE)
			)
			var item: Dictionary = visible_list[idx] if idx < visible_list.size() else {}
			_draw_slot(slot_rect, item, idx == selected_visible_idx, _is_upgrade(item) if not item.is_empty() else false)

	var weight_kg: float = _calc_total_weight()
	draw_string(ThemeDB.fallback_font, origin + Vector2(160, 186), "O: %d/30 | Nang: %.1f/%.0f kg" % [bag_items.size(), weight_kg, MAX_WEIGHT], HORIZONTAL_ALIGNMENT_LEFT, -1, 7, COL_MUTED)
	draw_string(ThemeDB.fallback_font, origin + Vector2(160, 200), "Chuot phai: Dung/Mac", HORIZONTAL_ALIGNMENT_LEFT, -1, 7, COL_MUTED)

	# 3. Right Column: Fixed Inspector (156x216)
	var right_origin: Vector2 = origin + Vector2(316, 8)
	_draw_bevel_box(Rect2(right_origin, Vector2(156, 216)), Color("#181512cc"))
	draw_string(ThemeDB.fallback_font, right_origin + Vector2(8, 14), "THONG TIN MON DO", HORIZONTAL_ALIGNMENT_LEFT, -1, 8, COL_TEXT)

	if not selected_item.is_empty():
		var zoom_rect := Rect2(right_origin + Vector2(8, 24), Vector2(32, 32))
		draw_rect(zoom_rect, COL_SLOT, true)
		var sel_id: String = str(selected_item.get("id", ""))
		if _item_textures.has(sel_id):
			draw_texture_rect(_item_textures[sel_id], Rect2(zoom_rect.position + Vector2(4, 4), Vector2(24, 24)), false)
		else:
			var item_col: Color = selected_item.get("color", Color.WHITE)
			draw_rect(Rect2(zoom_rect.position + Vector2(6, 6), Vector2(20, 20)), item_col, true)
		var rarity: String = str(selected_item.get("rarity", "common"))
		var r_col: Color = RARITY_COLORS.get(rarity, COL_TEXT)
		draw_rect(zoom_rect, r_col, false, 1.0)

		var plus: int = int(selected_item.get("plus", 0))
		var title_str: String = str(selected_item.get("name", "")) + (" +%d" % plus if plus > 0 else "")
		draw_string(ThemeDB.fallback_font, right_origin + Vector2(45, 38), title_str, HORIZONTAL_ALIGNMENT_LEFT, -1, 8, r_col)
		draw_string(ThemeDB.fallback_font, right_origin + Vector2(45, 50), rarity.to_upper(), HORIZONTAL_ALIGNMENT_LEFT, -1, 7, COL_MUTED)

		var lines: Array = selected_item.get("lines", [])
		for li in range(lines.size()):
			draw_string(ThemeDB.fallback_font, right_origin + Vector2(8, 74 + li * 13), str(lines[li]), HORIZONTAL_ALIGNMENT_LEFT, -1, 8, COL_TEXT)

		# Direct Stat Comparison (▲ / ▼)
		var itype: String = str(selected_item.get("type", ""))
		if EQUIP_SLOT_NAMES.has(itype):
			var cur_pwr: int = int(equipped[itype].get("power", 0)) if equipped.has(itype) else 0
			var diff: int = int(selected_item.get("power", 0)) - cur_pwr
			if diff > 0:
				draw_string(ThemeDB.fallback_font, right_origin + Vector2(8, 128), "^ +%d manh hon dang mac" % diff, HORIZONTAL_ALIGNMENT_LEFT, -1, 8, Color("#52945b"))
			elif diff < 0:
				draw_string(ThemeDB.fallback_font, right_origin + Vector2(8, 128), "v %d yeu hon dang mac" % diff, HORIZONTAL_ALIGNMENT_LEFT, -1, 8, Color("#ef4444"))
			else:
				draw_string(ThemeDB.fallback_font, right_origin + Vector2(8, 128), "= Bang mon dang mac", HORIZONTAL_ALIGNMENT_LEFT, -1, 8, COL_MUTED)

		# Link to Chat button
		var link_rect := Rect2(origin + Vector2(324, 198), Vector2(140, 18))
		_draw_bevel_box(link_rect, Color("#2c2520"))
		draw_string(ThemeDB.fallback_font, link_rect.position + Vector2(18, 12), "Gan len Chat [Link]", HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color("#d49b35"))


func _draw_slot(rect: Rect2, item: Dictionary, is_selected: bool, show_upgrade: bool) -> void:
	draw_rect(rect, COL_SLOT, true)
	draw_line(rect.position, rect.position + Vector2(rect.size.x, 0), COL_BEVEL_DARK, 1.0)
	draw_line(rect.position, rect.position + Vector2(0, rect.size.y), COL_BEVEL_DARK, 1.0)
	draw_line(rect.position + Vector2(0, rect.size.y), rect.position + rect.size, COL_BEVEL_LIGHT, 1.0)
	draw_line(rect.position + Vector2(rect.size.x, 0), rect.position + rect.size, COL_BEVEL_LIGHT, 1.0)

	if not item.is_empty():
		var icon_rect := Rect2(rect.position + Vector2(4, 4), Vector2(16, 16))
		var iid: String = str(item.get("id", ""))
		if _item_textures.has(iid):
			draw_texture_rect(_item_textures[iid], icon_rect, false)
		else:
			draw_rect(icon_rect, item.get("color", Color.WHITE), true)
		var r_col: Color = RARITY_COLORS.get(str(item.get("rarity", "common")), Color.WHITE)
		draw_rect(rect, r_col, false, 1.0)

		# Corner Badges: top-left (+N), top-right (^), bottom-right (qty)
		var plus: int = int(item.get("plus", 0))
		if plus > 0:
			draw_string(ThemeDB.fallback_font, rect.position + Vector2(2, 8), "+%d" % plus, HORIZONTAL_ALIGNMENT_LEFT, -1, 6, Color("#fde047"))
		if show_upgrade:
			draw_string(ThemeDB.fallback_font, rect.position + Vector2(16, 8), "^", HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color("#4ade80"))
		var qty: int = int(item.get("qty", 1))
		if qty > 1:
			draw_string(ThemeDB.fallback_font, rect.position + Vector2(14, 21), str(qty), HORIZONTAL_ALIGNMENT_LEFT, -1, 7, Color.WHITE)

	# 4-corner pixel selection cursor
	if is_selected:
		var c := Color("#fde047")
		var p: Vector2 = rect.position
		var s: Vector2 = rect.size
		draw_line(p, p + Vector2(5, 0), c, 1.5)
		draw_line(p, p + Vector2(0, 5), c, 1.5)
		draw_line(p + Vector2(s.x, 0), p + Vector2(s.x - 5, 0), c, 1.5)
		draw_line(p + Vector2(s.x, 0), p + Vector2(s.x, 5), c, 1.5)
		draw_line(p + Vector2(0, s.y), p + Vector2(5, s.y), c, 1.5)
		draw_line(p + Vector2(0, s.y), p + Vector2(0, s.y - 5), c, 1.5)
		draw_line(p + s, p + Vector2(s.x - 5, s.y), c, 1.5)
		draw_line(p + s, p + Vector2(s.x, s.y - 5), c, 1.5)


func _draw_bevel_box(rect: Rect2, fill: Color) -> void:
	draw_rect(rect, fill, true)
	draw_line(rect.position, rect.position + Vector2(rect.size.x, 0), COL_BEVEL_LIGHT, 1.0)
	draw_line(rect.position, rect.position + Vector2(0, rect.size.y), COL_BEVEL_LIGHT, 1.0)
	draw_line(rect.position + Vector2(0, rect.size.y), rect.position + rect.size, COL_BEVEL_DARK, 1.0)
	draw_line(rect.position + Vector2(rect.size.x, 0), rect.position + rect.size, COL_BEVEL_DARK, 1.0)
