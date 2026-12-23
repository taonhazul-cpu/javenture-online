"""Generates power-of-two 16-bit pixel art sprite sheets (64x64, 4x4 frames of 16x16)."""

from pathlib import Path
from PIL import Image, ImageDraw

SPRITE_SIZE = 16
SHEET_COLS = 4
SHEET_ROWS = 4
SHEET_DIM = SPRITE_SIZE * SHEET_COLS  # 64x64 (power-of-two)


PALETTES = {
    "bladeborn": {"body": (59, 130, 246, 255), "accent": (245, 208, 169, 255), "outline": (17, 24, 39, 255)},
    "slime_green": {"body": (34, 197, 94, 255), "accent": (187, 247, 208, 255), "outline": (20, 83, 45, 255)},
    "goblin_scout": {"body": (168, 85, 247, 255), "accent": (233, 213, 255, 255), "outline": (59, 7, 100, 255)},
    "elder_rowan": {"body": (217, 119, 6, 255), "accent": (253, 230, 138, 255), "outline": (69, 26, 3, 255)},
}


def draw_character_frame(draw: ImageDraw.ImageDraw, ox: int, oy: int, palette: dict, bob: int) -> None:
    outline = palette["outline"]
    body = palette["body"]
    accent = palette["accent"]

    # Torso
    draw.rectangle([ox + 3, oy + 7 + bob, ox + 12, oy + 14 + bob], fill=body, outline=outline)
    # Head
    draw.rectangle([ox + 4, oy + 2 + bob, ox + 11, oy + 7 + bob], fill=accent, outline=outline)
    # Eyes
    draw.point((ox + 6, oy + 5 + bob), fill=outline)
    draw.point((ox + 9, oy + 5 + bob), fill=outline)


def generate_sprite_sheet(name: str, out_dir: Path) -> Path:
    palette = PALETTES[name]
    img = Image.new("RGBA", (SHEET_DIM, SHEET_DIM), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    for row in range(SHEET_ROWS):
        for col in range(SHEET_COLS):
            bob = 1 if (col % 2 == 1) else 0
            draw_character_frame(draw, col * SPRITE_SIZE, row * SPRITE_SIZE, palette, bob)

    out_dir.mkdir(parents=True, exist_ok=True)
    out_path = out_dir / f"{name}_sheet.png"
    img.save(out_path, format="PNG")
    return out_path


def main() -> None:
    base_dir = Path(__file__).resolve().parent.parent
    out_dir = base_dir / "output" / "sprites"
    for name in PALETTES:
        path = generate_sprite_sheet(name, out_dir)
        print(f"[ai-pipeline] Generated 64x64 sprite sheet: {path}")


if __name__ == "__main__":
    main()
