"""Draw the original 16-pixel Eclipe module icons into one game texture."""

import re
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
MENU = ROOT / "game-menu/src/main"
SIZE = 16
COLUMNS = 8

INK = "#27143d"
SHADE = "#6033a0"
VIOLET = "#a45aef"
LILAC = "#cf99ff"
LIGHT = "#f4e3ff"


def line(color, *points, width=1):
    return lambda brush: brush.line(points, fill=color, width=width)


def box(color, bounds, outline=None):
    return lambda brush: brush.rectangle(bounds, fill=color, outline=outline)


def shape(color, *points, outline=None):
    return lambda brush: brush.polygon(points, fill=color, outline=outline)


def dots(color, *points):
    return lambda brush: brush.point(points, fill=color)


def spark(x, y, radius, color=LIGHT):
    return shape(color, (x, y-radius), (x+1, y-1), (x+radius, y), (x+1, y+1),
                 (x, y+radius), (x-1, y+1), (x-radius, y), (x-1, y-1))


ICONS = {
    "FPS": [
        box(INK, (1, 2, 14, 11), LILAC), line(LIGHT, (3, 8), (5, 8), (7, 4), (9, 8), (12, 6)),
        line(VIOLET, (7, 12), (7, 13)), line(VIOLET, (4, 14), (11, 14)),
    ],
    "CPS": [
        shape(SHADE, (6, 2), (10, 2), (12, 4), (12, 11), (10, 14), (5, 14), (3, 11), (3, 4), outline=LILAC),
        line(LIGHT, (5, 3), (5, 6)), line(INK, (4, 7), (11, 7)), dots(LIGHT, (1, 2), (13, 1), (14, 4)),
    ],
    "KEYS": [
        box(SHADE, (1, 4, 14, 12), LILAC), box(LIGHT, (3, 6, 4, 7)),
        box(LIGHT, (6, 6, 7, 7)), box(LIGHT, (9, 6, 10, 7)), box(VIOLET, (12, 6, 13, 7)),
        box(LILAC, (3, 9, 4, 10)), box(LIGHT, (6, 9, 12, 10)),
    ],
    "ARMOR": [
        shape(VIOLET, (5, 2), (7, 4), (8, 4), (10, 2), (14, 4), (13, 8), (11, 7), (11, 13),
              (4, 13), (4, 7), (2, 8), (1, 4), outline=LILAC),
        line(LIGHT, (3, 4), (5, 3), (7, 5), (8, 5), (10, 3)), line(SHADE, (5, 11), (10, 11)),
    ],
    "POSITION": [
        shape(VIOLET, (4, 2), (11, 2), (13, 4), (13, 8), (8, 14), (7, 14), (2, 8), (2, 4), outline=LILAC),
        box(INK, (6, 5, 9, 8)), dots(LIGHT, (6, 5), (7, 5), (6, 6)),
    ],
    "PING": [
        box(SHADE, (2, 11, 3, 13)), box(VIOLET, (5, 8, 6, 13)), box(LILAC, (8, 5, 9, 13)),
        box(LIGHT, (11, 2, 12, 13)), line(SHADE, (2, 14), (13, 14)),
    ],
    "EFFECTS": [
        box(LIGHT, (6, 1, 9, 3)), shape(INK, (6, 4), (9, 4), (9, 6), (12, 8), (12, 12),
              (10, 14), (5, 14), (3, 12), (3, 8), (6, 6), outline=LILAC),
        shape(VIOLET, (4, 10), (7, 9), (11, 10), (11, 12), (9, 13), (6, 13), (4, 12)),
        dots(LIGHT, (5, 8), (7, 11), (10, 11)),
    ],
    "DIRECTION": [
        line(VIOLET, (7, 1), (14, 7), (8, 14), (1, 8), (7, 1)),
        shape(LIGHT, (11, 4), (9, 9), (4, 11), (6, 6)), line(SHADE, (4, 11), (9, 8), (6, 6)),
    ],
    "SPEED": [
        line(LILAC, (2, 12), (2, 7), (5, 4), (10, 4), (13, 7), (13, 12)),
        line(SHADE, (3, 12), (12, 12)), line(LIGHT, (7, 11), (10, 7), width=2),
        dots(VIOLET, (4, 8), (7, 6), (11, 9)),
    ],
    "CLOCK": [
        shape(INK, (5, 2), (10, 2), (13, 5), (13, 10), (10, 13), (5, 13),
              (2, 10), (2, 5), outline=LILAC), line(LIGHT, (7, 4), (7, 8), (10, 8)),
        dots(VIOLET, (7, 11), (4, 7), (11, 7)),
    ],
    "SESSION": [
        line(LIGHT, (5, 2), (10, 2)), line(LILAC, (5, 3), (6, 6), (9, 9), (10, 12)),
        line(LILAC, (10, 3), (9, 6), (6, 9), (5, 12)), line(LIGHT, (4, 13), (11, 13)),
        shape(VIOLET, (6, 12), (7, 10), (8, 10), (9, 12)), dots(LILAC, (7, 6), (8, 6), (7, 8)),
    ],
    "BIOME": [
        shape(VIOLET, (2, 11), (6, 3), (9, 8), (11, 5), (14, 11)),
        line(LIGHT, (4, 7), (6, 3), (8, 7)), line(LILAC, (9, 8), (11, 5), (13, 8)),
        line(SHADE, (2, 13), (14, 13)), dots(LIGHT, (12, 2)),
    ],
    "ITEM_COUNT": [
        shape(SHADE, (3, 8), (8, 6), (12, 8), (12, 12), (8, 14), (3, 12), outline=VIOLET),
        shape(VIOLET, (3, 4), (8, 2), (12, 4), (12, 8), (8, 10), (3, 8), outline=LILAC),
        line(LIGHT, (3, 4), (8, 6), (12, 4)), line(SHADE, (8, 7), (8, 9)),
    ],
    "MEMORY": [
        box(INK, (1, 5, 14, 11), LILAC), box(VIOLET, (3, 7, 5, 9)), box(VIOLET, (7, 7, 8, 9)),
        box(VIOLET, (10, 7, 12, 9)), dots(LIGHT, (3, 12), (5, 12), (7, 12), (10, 12), (12, 12)),
    ],
    "SERVER": [
        box(INK, (2, 2, 13, 5), LILAC), box(INK, (2, 6, 13, 9), LILAC), box(INK, (2, 10, 13, 13), LILAC),
        dots(LIGHT, (4, 3), (4, 7), (4, 11)), dots(VIOLET, (10, 4), (10, 8), (10, 12)),
    ],
    "INVENTORY": [
        box(SHADE, (1, 3, 14, 13), LILAC), line(INK, (2, 8), (13, 8)), line(INK, (6, 4), (6, 12)),
        line(INK, (10, 4), (10, 12)), box(LIGHT, (3, 5, 4, 6)), dots(LILAC, (8, 10), (12, 6)),
    ],
    "DAY": [
        box(INK, (2, 3, 13, 13), LILAC), line(VIOLET, (2, 6), (13, 6)),
        line(LIGHT, (5, 2), (5, 4)), line(LIGHT, (10, 2), (10, 4)), spark(8, 10, 2, LILAC),
    ],
    "COMBO": [
        line(VIOLET, (3, 4), (3, 11), width=2), line(VIOLET, (7, 4), (7, 11), width=2),
        line(VIOLET, (11, 4), (11, 11), width=2), line(LIGHT, (2, 11), (13, 4), width=2),
    ],
    "CROSSHAIR": [
        line(LILAC, (7, 1), (7, 5)), line(LILAC, (7, 9), (7, 14)), line(LILAC, (1, 7), (5, 7)),
        line(LILAC, (9, 7), (14, 7)), dots(LIGHT, (7, 7)),
        dots(SHADE, (3, 3), (11, 3), (3, 11), (11, 11)),
    ],
    "SHIELD": [
        shape(SHADE, (2, 3), (7, 1), (13, 3), (12, 9), (8, 14), (3, 10), outline=LILAC),
        shape(VIOLET, (7, 3), (11, 4), (10, 9), (8, 11), (7, 10)), line(LIGHT, (4, 4), (7, 3), (7, 10)),
    ],
    "LOW_FIRE": [
        shape(VIOLET, (3, 12), (3, 8), (6, 10), (6, 4), (9, 7), (10, 3), (13, 8), (13, 12), outline=LILAC),
        shape(LIGHT, (6, 12), (8, 9), (10, 12)), line(SHADE, (2, 14), (14, 14)),
    ],
    "HIT_COLOR": [
        shape(VIOLET, (5, 2), (10, 2), (13, 5), (13, 9), (10, 12), (8, 12), (7, 14), (4, 14),
              (2, 12), (2, 6), outline=LILAC),
        dots(LIGHT, (6, 5), (9, 5), (10, 8), (6, 10)), dots(INK, (7, 11), (8, 11)),
    ],
    "HIT_PARTICLES": [spark(6, 8, 5), spark(12, 4, 2, VIOLET), spark(12, 11, 2, LILAC), dots(VIOLET, (2, 3), (4, 14))],
    "HITBOXES": [
        line(LILAC, (1, 5), (9, 5), (9, 13), (1, 13), (1, 5)),
        line(VIOLET, (5, 2), (13, 2), (13, 10), (9, 13)),
        line(LIGHT, (1, 5), (5, 2)), line(LIGHT, (9, 5), (13, 2)),
        line(SHADE, (5, 3), (5, 10), (12, 10)),
    ],
    "HURT_CAMERA": [
        shape(SHADE, (2, 6), (10, 3), (13, 10), (5, 13), outline=LILAC),
        shape(INK, (6, 7), (8, 6), (10, 8), (8, 10), outline=LIGHT),
        line(VIOLET, (11, 2), (14, 4), (14, 6)), dots(LIGHT, (2, 2)),
    ],
    "DAMAGE_TINT": [
        line(LILAC, (1, 5), (1, 1), (5, 1)), line(VIOLET, (10, 1), (14, 1), (14, 5)),
        line(VIOLET, (1, 10), (1, 14), (5, 14)), line(LILAC, (10, 14), (14, 14), (14, 10)),
        shape(LIGHT, (7, 4), (8, 4), (8, 8), (11, 8), (7, 12), (7, 9), (4, 9)),
    ],
    "VIEWMODEL": [
        shape(SHADE, (3, 10), (8, 5), (9, 7), (11, 6), (14, 9), (13, 12), (7, 14),
              outline=LILAC), line(LIGHT, (3, 10), (7, 6)), line(VIOLET, (5, 12), (10, 8)),
        line(LIGHT, (1, 5), (1, 2), (4, 2)),
    ],
    "MOTION_BLUR": [
        shape(VIOLET, (9, 3), (14, 7), (9, 12), (5, 8), outline=LILAC),
        line(SHADE, (2, 5), (6, 5)), line(LIGHT, (1, 8), (8, 8)), line(SHADE, (3, 11), (6, 11)),
    ],
    "FULLBRIGHT": [
        shape(LIGHT, (5, 5), (10, 5), (10, 10), (5, 10)),
        line(LILAC, (7, 1), (7, 3)), line(LILAC, (7, 12), (7, 14)), line(LILAC, (1, 7), (3, 7)),
        line(LILAC, (12, 7), (14, 7)), dots(VIOLET, (3, 3), (11, 3), (3, 11), (11, 11)),
    ],
    "ZOOM": [
        shape(INK, (4, 2), (8, 2), (10, 4), (10, 8), (8, 10), (4, 10), (2, 8), (2, 4), outline=LILAC),
        line(VIOLET, (10, 10), (14, 14), width=2), line(LIGHT, (4, 6), (8, 6)), line(LIGHT, (6, 4), (6, 8)),
    ],
    "SKIN_LAYERS": [
        box(SHADE, (5, 2, 13, 10), VIOLET), box(INK, (2, 5, 10, 13), LILAC),
        box(VIOLET, (4, 7, 8, 8)), dots(LIGHT, (4, 9), (8, 9)), line(LILAC, (5, 11), (7, 11)),
    ],
    "ITEM_PHYSICS": [
        shape(VIOLET, (5, 10), (10, 8), (14, 10), (10, 12), (5, 11), outline=LILAC),
        line(SHADE, (2, 13), (14, 13)), line(LIGHT, (7, 2), (7, 7)), line(LIGHT, (5, 5), (7, 7), (9, 5)),
    ],
    "BLOCK_OUTLINE": [
        shape(INK, (2, 5), (7, 2), (13, 5), (13, 11), (7, 14), (2, 11), outline=LILAC),
        line(LIGHT, (2, 5), (7, 8), (13, 5)), line(VIOLET, (7, 8), (7, 14)),
    ],
    "FOG": [
        line(LILAC, (3, 4), (9, 4), (10, 5), (14, 5)), line(VIOLET, (1, 7), (6, 7), (7, 8), (12, 8)),
        line(LIGHT, (2, 10), (10, 10), (11, 11), (14, 11)), line(SHADE, (4, 13), (11, 13)),
    ],
    "WEATHER": [
        shape(SHADE, (1, 7), (3, 5), (5, 5), (6, 3), (10, 3), (12, 6), (14, 7),
              (13, 9), (2, 9), outline=LILAC),
        line(LIGHT, (5, 10), (4, 12)), line(VIOLET, (9, 10), (8, 13)), line(LIGHT, (13, 10), (12, 12)),
    ],
    "TIME": [
        shape(VIOLET, (8, 2), (5, 4), (5, 8), (8, 11), (12, 10), (11, 12), (8, 14), (5, 13),
              (2, 10), (2, 6), (4, 3), outline=LILAC), spark(11, 5, 3),
    ],
    "GLINT": [
        shape(SHADE, (2, 6), (7, 2), (12, 6), (7, 13), outline=LILAC),
        line(VIOLET, (2, 6), (12, 6)), line(LILAC, (7, 3), (7, 12)), spark(11, 5, 3),
    ],
    "LIGHTS": [
        shape(VIOLET, (5, 7), (5, 4), (7, 2), (10, 2), (12, 4), (12, 7), (10, 9), (10, 12),
              (7, 12), (7, 9), outline=LILAC),
        line(LIGHT, (7, 5), (8, 4), (9, 4)), line(SHADE, (7, 11), (10, 11)), line(LIGHT, (8, 14), (9, 14)),
        dots(LIGHT, (2, 5), (3, 10), (14, 5)),
    ],
    "OLD_ANIMATIONS": [
        shape(VIOLET, (11, 2), (13, 2), (13, 4), (7, 10), (8, 11), (7, 12), (5, 11),
              (3, 14), (2, 13), (5, 10), (4, 8), (5, 7), (6, 8), outline=LILAC),
        line(LIGHT, (9, 5), (12, 2)), line(SHADE, (2, 3), (4, 2), (6, 2)), dots(LILAC, (1, 5)),
    ],
    "PARTICLE_STYLE": [
        shape(VIOLET, (5, 12), (10, 3), (13, 5), (7, 14), outline=LILAC),
        line(LIGHT, (9, 5), (12, 7)), spark(4, 5, 3), dots(VIOLET, (12, 11), (13, 12), (2, 10)),
    ],
    "CULLING": [
        shape(INK, (1, 8), (4, 5), (7, 4), (10, 5), (14, 8), (10, 11), (7, 12), (4, 11), outline=VIOLET),
        box(LILAC, (6, 6, 9, 9)), line(INK, (2, 13), (13, 2), width=3), line(LIGHT, (2, 13), (13, 2)),
    ],
    "DYNAMIC_FPS": [
        shape(VIOLET, (8, 1), (4, 8), (7, 8), (6, 14), (12, 6), (8, 6), (10, 1), outline=LILAC),
        line(LIGHT, (8, 2), (5, 7)), line(SHADE, (2, 4), (4, 4)), line(SHADE, (11, 11), (14, 11)),
    ],
    "PARTICLE_OPT": [
        spark(5, 5, 3), spark(10, 8, 3, VIOLET), dots(LILAC, (13, 3), (2, 10), (12, 11)),
        line(LIGHT, (4, 12), (6, 14), (10, 10)),
    ],
    "BACKGROUND_FPS": [
        box(SHADE, (4, 2, 14, 10), VIOLET), box(INK, (1, 5, 11, 13), LILAC),
        line(LIGHT, (5, 7), (5, 11)), line(LIGHT, (7, 7), (7, 11)),
    ],
    "ENTITY_DISTANCE": [
        box(LILAC, (2, 4, 4, 6)), shape(VIOLET, (1, 9), (2, 7), (4, 7), (5, 9), (5, 10), (1, 10)),
        box(LILAC, (11, 3, 13, 5)), line(VIOLET, (10, 9), (10, 7), (12, 6), (14, 7), (14, 9)),
        line(LIGHT, (2, 13), (13, 13)), line(LIGHT, (2, 12), (2, 14)), line(LIGHT, (13, 12), (13, 14)),
    ],
    "PARTICLE_LIMIT": [
        line(LILAC, (1, 2), (14, 2), (10, 6), (9, 8), (9, 12), (6, 14), (6, 8), (5, 6), (1, 2)),
        dots(VIOLET, (5, 4), (7, 4), (10, 4)), dots(LIGHT, (7, 6)),
    ],
    "SPRINT": [
        shape(VIOLET, (6, 4), (9, 4), (10, 6), (14, 9), (14, 12), (3, 12), (3, 9),
              (6, 8), outline=LILAC),
        line(LIGHT, (4, 11), (13, 11)), dots(LIGHT, (7, 6), (8, 7)),
        line(SHADE, (1, 5), (4, 5)), line(VIOLET, (1, 7), (3, 7)),
    ],
    "SNEAK": [
        shape(SHADE, (3, 9), (4, 5), (7, 3), (10, 3), (13, 6), (13, 9), (9, 11), (5, 11), outline=LILAC),
        line(INK, (4, 8), (8, 7), (12, 8)), dots(LIGHT, (6, 8), (10, 8)), line(VIOLET, (2, 13), (14, 13)),
    ],
    "TIMESTAMPS": [
        shape(INK, (2, 3), (13, 3), (13, 10), (7, 10), (4, 13), (4, 10), (2, 10), outline=LILAC),
        line(LIGHT, (7, 5), (7, 7), (10, 7)), dots(VIOLET, (4, 5), (11, 8)),
    ],
    "SCREENSHOTS": [
        box(SHADE, (5, 3, 10, 5), LILAC), box(INK, (1, 5, 14, 12), LILAC),
        box(VIOLET, (5, 6, 10, 11), LIGHT), box(INK, (7, 8, 8, 9)), dots(LIGHT, (12, 7)),
    ],
    "WAYPOINTS": [
        line(LIGHT, (3, 2), (3, 13)), shape(VIOLET, (4, 3), (13, 3), (10, 6), (13, 9), (4, 9), outline=LILAC),
        line(SHADE, (1, 14), (7, 14)), dots(LIGHT, (5, 4)),
    ],
    "FRIENDS": [
        box(VIOLET, (9, 3, 12, 6)), shape(SHADE, (8, 12), (8, 9), (10, 8), (13, 8), (14, 10), (14, 12), outline=VIOLET),
        box(LILAC, (3, 3, 6, 6)), shape(VIOLET, (1, 13), (1, 10), (3, 8), (6, 8), (8, 10), (8, 13), outline=LILAC),
        dots(LIGHT, (4, 4), (5, 4), (10, 4)),
    ],
    "DISCORD": [
        shape(VIOLET, (1, 10), (3, 5), (6, 4), (9, 4), (12, 5), (14, 10),
              (11, 12), (9, 10), (6, 10), (4, 12), outline=LILAC),
        box(LIGHT, (4, 7, 5, 8)), box(LIGHT, (10, 7, 11, 8)), line(SHADE, (6, 9), (9, 9)),
    ],
    "NOTIFICATIONS": [
        shape(VIOLET, (3, 10), (5, 8), (5, 5), (6, 3), (9, 3), (10, 5), (10, 8), (12, 10),
              (12, 11), (3, 11), outline=LILAC),
        line(LIGHT, (6, 13), (9, 13)), dots(LIGHT, (7, 2), (8, 2), (3, 5), (12, 5)),
    ],
    "INVENTORY_SCALE": [
        box(INK, (3, 4, 12, 12), VIOLET),
        line(LILAC, (1, 6), (1, 2), (5, 2)), line(LILAC, (10, 14), (14, 14), (14, 10)),
        line(LIGHT, (5, 9), (10, 9)), dots(LIGHT, (5, 6), (8, 6), (10, 6)),
    ],
}

module_source = MENU / "java/com/eclipe/arcanum/menu/Modules.java"
features = re.findall(r"^        ([A-Z_]+)\(\"[^\"]+\", Category\.", module_source.read_text(encoding="utf-8"), re.M)
if len(features) != len(ICONS) or set(features) != ICONS.keys():
    raise ValueError(f"Module icons and module catalog differ: {set(features) ^ ICONS.keys()}")

texture = Image.new("RGBA", (SIZE * COLUMNS, SIZE * ((len(features) + COLUMNS - 1) // COLUMNS)))
silhouettes = set()
for index, feature in enumerate(features):
    tile = Image.new("RGBA", (SIZE, SIZE))
    brush = ImageDraw.Draw(tile)
    for paint in ICONS[feature]:
        paint(brush)
    silhouette = tile.getchannel("A").tobytes()
    if not tile.getbbox() or silhouette in silhouettes:
        raise ValueError(f"Missing or duplicate icon silhouette for {feature}")
    silhouettes.add(silhouette)
    texture.paste(tile, ((index % COLUMNS) * SIZE, (index // COLUMNS) * SIZE))

texture.save(MENU / "resources/assets/eclipe_menu/textures/gui/module-icons.png")
print(f"Drew {len(features)} distinct module icons.")
