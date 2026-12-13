"""Build the title lettering and sprites and losslessly pack the original backdrop."""

from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageOps

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'game-menu/src/main/resources/assets/eclipe_menu/textures/gui'
OUT.mkdir(parents=True, exist_ok=True)

GLYPHS = {
    'E': ('11111', '11000', '11000', '11110', '11000', '11000', '11111'),
    'C': ('01111', '11000', '11000', '11000', '11000', '11000', '01111'),
    'L': ('11000', '11000', '11000', '11000', '11000', '11000', '11111'),
    'I': ('111', '010', '010', '010', '010', '010', '111'),
    'P': ('11110', '11011', '11011', '11110', '11000', '11000', '11000'),
    'N': ('11001', '11101', '11101', '11011', '11011', '11001', '11001'),
    'T': ('11111', '00100', '00100', '00100', '00100', '00100', '00100'),
    ' ': ('00',) * 7,
}

def tint(mask, color):
    result = Image.new('RGBA', mask.size, color)
    result.putalpha(mask)
    return result

title = 'ECLIPE CLIENT'
pixel = 7
padding = 20
width = sum(len(GLYPHS[char][0]) + 1 for char in title) * pixel - pixel + padding * 2
height = pixel * 7 + padding * 2 + 11
mask = Image.new('L', (width, height))
draw = ImageDraw.Draw(mask)
x = padding
for char in title:
    for row, line in enumerate(GLYPHS[char]):
        for col, value in enumerate(line):
            if value == '1':
                px, py = x + col * pixel, padding + row * pixel
                draw.rectangle((px, py, px + pixel - 1, py + pixel - 1), fill=255)
    x += (len(GLYPHS[char][0]) + 1) * pixel

outline = mask.filter(ImageFilter.MaxFilter(5))
glow = tint(outline.filter(ImageFilter.GaussianBlur(7)), '#bf4bff')
glow.save(OUT / 'logo-glow.png')
logo = Image.new('RGBA', mask.size)
for depth in range(10, 0, -1):
    logo.alpha_composite(tint(outline, '#2e1065' if depth > 4 else '#631aa0'), (depth // 2, depth))
logo.alpha_composite(tint(outline, '#bd6aff'))
face = Image.new('RGB', mask.size)
face_draw = ImageDraw.Draw(face)
for y in range(height):
    t = min(1, max(0, (y - padding) / (pixel * 7)))
    value = round(255 - t * 75)
    face_draw.line((0, y, width, y), fill=(value, max(0, value - 6), min(255, value + 12)))
logo.paste(face, (0, 0), mask)
edge = Image.new('L', mask.size)
edge.paste(mask, (0, 2))
logo.alpha_composite(tint(ImageChops.subtract(mask, edge), '#fffaff'))
logo.save(OUT / 'logo.png')

PALETTE = {
    'o': '#170c29', 'p': '#8e4ad6', 'n': '#d694ff', 'w': '#f3dcff',
    'g': '#64618a', 's': '#a9a4c8', 'm': '#554571', 'a': '#a85cf7',
}

ICONS = [
    # Grass block, player group, portal, blocks, cape, crystal, gear, power.
    ('....oo......', '..oowwoo....', 'oowwwwwwoo..', 'onppnnppaao.', 'onnooaaaapo.', 'onmppaaappa.', 'onmpaapmppa.', 'onmpaappppo.', '.oonpappoo..', '...ooooo....'),
    ('..ooo.ooo...', '.owwn.onpo..', '.owwn.onpo..', '..oo...oo...', '..ooo..oooo.', '.onwwo.onpo.', 'onwwnnomppo.', 'onwwnnomppo.', 'oooooo.oooo.', '............'),
    ('..oooooo....', '.omssggmo...', '.osnpnpgo...', '.ogpwnpso...', '.osnnwpgo...', '.ogpnpnso...', '.osnppwgo...', '.ognpnoso...', '.omggmgmo...', '..oooooo....'),
    ('....ooo.....', '...ownsno...', '...onnpo....', '.ooonpooo...', 'owonoonwno..', 'onpomonnpo..', 'oppooonppo..', '.ooogg.oo...', '...oggo.....', '....oo......'),
    ('..oooooo....', '.ownnnnwo...', '.onppppno...', '.onwnppno...', '.onpwnpno...', 'onpppwnno...', 'onpppppno...', 'onwnnnwno...', 'ooooooooo...', '............'),
    ('.....o......', '....owo.....', '...ownpo....', '..ownpnpo...', '.ownppnnpo..', '.onnpawnpo..', '..opawapo...', '...opapo....', '....opo.....', '.....o......'),
    ('....ooo.....', '..o.ono.o...', '.onoonoono..', '..onwwnno...', '.onwooonno..', '.onwoonnno..', '..onwnnno...', '.onoonoono..', '..o.ono.o...', '....ooo.....'),
    ('.....oo.....', '.....wo.....', '...o.wo.o...', '..ow.wo.no..', '.ow..wo..no.', '.on......po.', '.on......po.', '..on....po..', '...onnppo...', '....oooo....'),
]

sheet = Image.new('RGBA', (16 * len(ICONS), 16))
for index, rows in enumerate(ICONS):
    for y, row in enumerate(rows):
        for x, color in enumerate(row):
            if color in PALETTE:
                ImageDraw.Draw(sheet).point((index * 16 + x + 2, y + 3), fill=PALETTE[color])
sheet.save(OUT / 'icons.png')

Image.new('RGB', (64, 64), '#ffffff').save(OUT / 'cosmetic.png')

for name, size in [('particle', 16), ('rim', 64)]:
    halo = Image.new('L', (size, size))
    inset = size // 3
    ImageDraw.Draw(halo).ellipse((inset, inset, size - inset - 1, size - inset - 1), fill=255)
    halo = ImageOps.autocontrast(halo.filter(ImageFilter.GaussianBlur(size / 7)))
    tint(halo, '#a855f7').save(OUT / f'{name}.png')

with Image.open(ROOT / 'public/backgrounds/eclipse.webp') as original:
    original.save(OUT / 'eclipse-original.png', optimize=True)
