extends Control

## Virtual joystick for mouse/touch movement on top-down 16-bit client.

@export var max_radius: float = 34.0
@export var knob_radius: float = 13.0
@export var deadzone: float = 0.15

var output_vector: Vector2 = Vector2.ZERO
var _dragging: bool = false
var _touch_index: int = -1


func _ready() -> void:
	custom_minimum_size = Vector2(max_radius * 2.0 + 16.0, max_radius * 2.0 + 16.0)
	queue_redraw()


func _gui_input(event: InputEvent) -> void:
	var center := size * 0.5
	if event is InputEventScreenTouch:
		if event.pressed and _touch_index == -1:
			_touch_index = event.index
			_dragging = true
			_update_knob(event.position - center)
		elif not event.pressed and event.index == _touch_index:
			_reset_knob()
	elif event is InputEventScreenDrag and event.index == _touch_index:
		_update_knob(event.position - center)
	elif event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_LEFT:
		if event.pressed:
			_dragging = true
			_update_knob(event.position - center)
		else:
			_reset_knob()
	elif event is InputEventMouseMotion and _dragging:
		_update_knob(event.position - center)


func _update_knob(offset: Vector2) -> void:
	var clamped := offset.limit_length(max_radius)
	var normalized := clamped / max_radius
	if normalized.length() < deadzone:
		output_vector = Vector2.ZERO
	else:
		output_vector = normalized.normalized() * min(1.0, normalized.length())
	queue_redraw()


func _reset_knob() -> void:
	_dragging = false
	_touch_index = -1
	output_vector = Vector2.ZERO
	queue_redraw()


func _draw() -> void:
	var center := size * 0.5
	draw_circle(center, max_radius, Color(0.1, 0.12, 0.15, 0.55))
	draw_arc(center, max_radius, 0.0, TAU, 32, Color(0.85, 0.88, 0.92, 0.65), 1.5)
	var knob_pos := center + output_vector * max_radius
	draw_circle(knob_pos, knob_radius, Color(0.95, 0.82, 0.35, 0.85))
