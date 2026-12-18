"""Build the wardrobe's transparent, tintable particle sprite atlas."""
from pathlib import Path
from PIL import Image, ImageDraw

TILE = 24
COLS = 8
atlas = Image.new("RGBA", (COLS * TILE, 3 * TILE))


def sprite(index, paint):
    tile = Image.new("RGBA", (TILE, TILE))
    paint(ImageDraw.Draw(tile))
    atlas.paste(tile, (index % COLS * TILE, index // COLS * TILE))


white = (255, 255, 255, 255)
shade = (174, 174, 174, 255)
light = (240, 240, 240, 255)
outline = (86, 86, 86, 255)
flame = [(4, 16), (7, 9), (10, 12), (10, 6), (15, 2), (14, 9), (19, 13), (19, 18), (15, 22), (8, 21)]
star = [(12, 2), (14, 9), (22, 12), (14, 14), (12, 22), (10, 14), (2, 12), (10, 10)]
crown = [(2, 5), (8, 11), (12, 2), (16, 11), (22, 5), (20, 20), (4, 20)]

sprite(0, lambda d: (d.polygon(flame, fill=shade), d.polygon([(8, 18), (12, 9), (16, 17), (14, 21), (10, 21)], fill=white)))
sprite(1, lambda d: ([d.line((12, 3, 12, 21), fill=white, width=2),
                     d.line((4, 7, 20, 17), fill=white, width=2), d.line((4, 17, 20, 7), fill=white, width=2)],
                    d.polygon([(12, 7), (17, 12), (12, 17), (7, 12)], outline=shade, width=2)))
sprite(2, lambda d: (d.polygon([(3, 6), (6, 3), (10, 3), (12, 6), (15, 3), (19, 3), (22, 6), (22, 11), (12, 21), (3, 11)], fill=white),
                    d.line((5, 8, 6, 6, 9, 6), fill=shade, width=2)))
sprite(3, lambda d: (d.polygon([(2, 14), (7, 5), (10, 9), (13, 3), (21, 12), (17, 21), (9, 18)], fill=shade),
                    d.line((5, 14, 10, 12, 15, 15, 19, 11), fill=white, width=2), d.point((12, 9), fill=white)))
sprite(4, lambda d: (d.ellipse((3, 3, 21, 21), outline=white, width=2), d.arc((6, 6, 18, 18), 190, 270, fill=light, width=2)))
sprite(5, lambda d: (d.polygon([(3, 15), (6, 11), (9, 10), (7, 3), (12, 6), (16, 4), (17, 10), (22, 12), (20, 16), (13, 20), (7, 18)], fill=shade),
                    d.rectangle((14, 10, 16, 11), fill=white), d.line((11, 16, 19, 14), fill=light, width=2)))
sprite(6, lambda d: (d.arc((2, 2, 21, 21), 22, 340, fill=white, width=3), d.arc((7, 7, 16, 16), 120, 410, fill=shade, width=2)))
sprite(7, lambda d: d.polygon([(13, 1), (6, 13), (11, 13), (8, 23), (20, 9), (14, 9), (18, 1)], fill=white))
sprite(8, lambda d: d.polygon(star, fill=white))
sprite(9, lambda d: (d.polygon([(5, 18), (6, 12), (11, 5), (11, 12), (18, 2), (17, 11), (20, 17), (15, 22), (9, 21)], fill=shade),
                    d.polygon([(9, 18), (14, 10), (16, 17), (14, 21), (11, 21)], fill=white)))
sprite(10, lambda d: (d.polygon([(12, 2), (15, 8), (19, 15), (17, 20), (12, 22), (7, 20), (5, 15)], fill=white),
                     d.line((8, 14, 8, 17, 10, 19), fill=shade, width=2)))
sprite(11, lambda d: (d.polygon([(12, 2), (21, 12), (12, 22), (3, 12)], outline=white, width=2),
                     d.polygon([(12, 7), (17, 12), (12, 17), (7, 12)], fill=shade)))
sprite(12, lambda d: (d.ellipse((2, 7, 22, 17), outline=shade, width=2), d.arc((2, 7, 22, 17), 0, 172, fill=white, width=2)))
sprite(13, lambda d: (d.polygon([(4, 7), (9, 4), (13, 6), (17, 3), (20, 6), (19, 12), (15, 17), (8, 20), (4, 15)], fill=white),
                     d.line((7, 17, 12, 14, 15, 9), fill=shade, width=2)))
sprite(14, lambda d: (d.polygon([(3, 18), (5, 9), (11, 4), (21, 3), (20, 12), (16, 18), (8, 21)], fill=shade),
                     d.line((3, 22, 11, 13, 18, 6), fill=white, width=2), d.line((11, 13, 11, 8), fill=white)))
sprite(15, lambda d: (d.polygon(crown, fill=outline),
                     d.polygon([(4, 8), (8, 13), (12, 5), (16, 13), (20, 8), (19, 18), (5, 18)], fill=white),
                     d.line((6, 16, 18, 16), fill=shade, width=2),
                     d.polygon([(12, 10), (14, 13), (12, 15), (10, 13)], fill=shade)))
sprite(16, lambda d: (d.polygon([(12, 2), (22, 12), (12, 22), (2, 12)], outline=white, width=2),
                     d.line((8, 15, 8, 8, 15, 8, 13, 12, 16, 16), fill=light, width=2)))
sprite(17, lambda d: (d.ellipse((2, 5, 22, 19), outline=white, width=2), d.ellipse((5, 8, 19, 16), outline=shade, width=2)))
sprite(18, lambda d: (d.polygon([(2, 4), (12, 6), (20, 11), (16, 19), (11, 14), (6, 15)], fill=shade),
                     d.line((3, 5, 11, 7, 19, 11), fill=white, width=2)))
sprite(19, lambda d: [d.ellipse((i, i, 23 - i, 23 - i), fill=(255, 255, 255, (i + 1) ** 2 * 3 // 2)) for i in range(11)])
sprite(20, lambda d: d.rectangle((2, 2, 21, 21), fill=white))
sprite(21, lambda d: (d.polygon(star, fill=outline),
                     d.polygon([(12, 5), (14, 10), (19, 12), (14, 14), (12, 19), (10, 14), (5, 12), (10, 10)], fill=white)))

output = Path(__file__).resolve().parents[1] / "game-menu/src/main/resources/assets/eclipe_menu/textures/gui/particle-sprites.png"
atlas.save(output)
