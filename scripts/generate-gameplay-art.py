"""Render Eclipe's pixel wardrobe previews and shadow mantle texture."""

from pathlib import Path

from PIL import Image, ImageDraw

root = Path(__file__).resolve().parents[1]
textures = root / 'game-menu/src/main/resources/assets/eclipe_menu/textures'
sprites = Image.new('RGBA', (216, 24))
white = (255, 255, 255, 255)
shade = (185, 172, 202, 255)
silhouettes = (
    [(1, 4), (5, 6), (5, 8), (8, 9), (8, 11), (11, 12), (13, 12), (16, 9), (19, 7), (23, 4),
     (22, 12), (20, 14), (19, 17), (16, 18), (16, 20), (13, 17), (11, 17), (8, 20), (8, 18), (5, 17), (5, 14), (2, 12)],
    [(5, 7), (9, 5), (15, 5), (19, 7), (19, 10), (15, 12), (9, 12), (5, 10)],
    [(6, 16), (7, 13), (9, 13), (10, 8), (13, 5), (16, 5), (15, 7), (15, 11), (17, 14), (20, 15), (20, 18), (4, 18)],
    [(3, 8), (7, 13), (9, 12), (11, 6), (13, 6), (15, 12), (17, 13), (21, 8), (19, 19), (5, 19)],
    [(20, 2), (23, 2), (22, 5), (10, 17), (12, 19), (10, 21), (8, 19), (4, 23), (2, 21), (6, 17), (4, 15), (6, 13), (8, 15)],
    [(7, 4), (16, 4), (16, 7), (19, 7), (19, 19), (16, 21), (7, 21), (4, 19), (4, 7), (7, 7)],
    [(12, 3), (14, 10), (20, 12), (14, 14), (12, 21), (10, 14), (4, 12), (10, 10)],
    [(6, 4), (18, 4), (20, 7), (19, 15), (12, 21), (5, 15), (4, 7)],
    [(12, 2), (17, 8), (18, 15), (12, 22), (6, 15), (7, 8)],
)

for index, vertices in enumerate(silhouettes):
    tile = Image.new('RGBA', (24, 24))
    brush = ImageDraw.Draw(tile)
    brush.polygon(vertices, fill=shade, outline=white)
    if index == 1:
        brush.polygon([(8, 8), (10, 7), (14, 7), (16, 8), (14, 10), (10, 10)], fill=(0, 0, 0, 0))
    if index in (0, 3, 5, 7, 8):
        brush.line([(12, 8), (12, 17)], fill=white)
    if index == 6:
        brush.point([(4, 4), (19, 6), (18, 19), (6, 18)], fill=white)
    sprites.alpha_composite(tile, (24 * index, 0))

(textures / 'gui').mkdir(parents=True, exist_ok=True)
sprites.save(textures / 'gui/wardrobe-icons.png')
cape = Image.new('RGBA', (64, 32))
brush = ImageDraw.Draw(cape)
for x in (1, 12):
    for y in range(1, 17):
        brush.line((x, y, x + 9, y), fill=(29 + y * 2, 16 + y, 48 + y * 3, 255))
    brush.rectangle((x, 1, x + 9, 16), outline='#9166ca')
    brush.polygon([(x + 5, 4), (x + 8, 8), (x + 5, 12), (x + 2, 8)], outline='#cc9aff', fill='#5e388a')
brush.rectangle((0, 1, 0, 16), fill='#613b8a')
brush.rectangle((11, 1, 11, 16), fill='#613b8a')
brush.rectangle((1, 0, 20, 0), fill='#8f68bf')
(textures / 'capes').mkdir(parents=True, exist_ok=True)
cape.save(textures / 'capes/cape-shadow-mantle.png')
