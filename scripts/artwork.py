"""Generate the original launcher icon and procedural pixel textures."""
from pathlib import Path
import math
import random
from PIL import Image, ImageDraw

root = Path(__file__).resolve().parents[1]
icons = root / "src-tauri" / "icons"
icons.mkdir(parents=True, exist_ok=True)
icon = Image.new("RGBA", (512, 512))
draw = ImageDraw.Draw(icon)
draw.rounded_rectangle((16, 16, 496, 496), radius=121, fill="#150f25")
draw.ellipse((76, 76, 436, 436), outline="#42276b", width=3)
draw.arc((112, 110, 405, 403), 28, 315, fill="#b486ff", width=30)
draw.arc((129, 127, 388, 386), 42, 307, fill="#6c3bc9", width=6)
draw.polygon([(367, 105), (380, 148), (424, 162), (380, 176), (367, 219), (353, 176), (310, 162), (353, 148)], fill="#f3e7ff")
icon.resize((256, 256), Image.Resampling.LANCZOS).save(icons / "icon.png")
icon.save(icons / "icon.ico", sizes=[(16,16), (24,24), (32,32), (48,48), (64,64), (128,128), (256,256)])

skins = root / "public" / "default-skins"
skins.mkdir(parents=True, exist_ok=True)
random.seed(73)
for label, cloth, metal, skin in [
    ("arcanum", (43,31,76), (130,82,221), (179,128,108)),
    ("lunar", (24,51,74), (54,169,209), (160,113,103)),
    ("ember", (66,35,42), (211,100,59), (183,127,81)),
]:
    image = Image.new("RGBA", (64, 64))
    def region(box, color, variance=8):
        x, y, w, h = box
        for yy in range(y, y+h):
            for xx in range(x, x+w):
                delta = random.randrange(-variance, variance + 1)
                image.putpixel((xx, yy), tuple(max(0,min(255,c+delta)) for c in color) + (255,))
    region((8,0,16,8), (40,28,52))
    region((0,8,32,8), (45,32,59))
    region((9,10,6,6), skin, 5)
    region((9,11,2,1), metal, 0)
    region((13,11,2,1), metal, 0)
    region((11,14,2,1), (115,78,79), 2)
    for x,y,w,h in [(16,16,24,16),(40,16,16,16),(0,16,16,16),(16,48,16,16),(32,48,16,16)]:
        region((x,y,w,h), cloth, 7)
    for box in [(20,20,8,2),(22,22,4,2),(23,24,2,1),(20,28,8,1),(44,23,4,2),(36,55,4,2),(4,28,4,3),(20,60,4,3)]:
        region(box, metal)
    for box in [(44,29,4,3),(36,61,4,3)]:
        region(box, (51,46,66))
    region((8,32,8,2), (37,22,55))
    region((8,34,1,6), (46,28,65))
    region((15,34,1,6), (46,28,65))
    image.save(skins / f"{label}.png")

capes = root / "public" / "cosmetic-assets"
capes.mkdir(parents=True, exist_ok=True)
for label, color in [
    ("arcanum", "#8b5cf6"), ("lunar", "#78bfff"), ("void", "#746098"),
    ("galaxy", "#b37bf9"), ("crimson", "#fc646f"), ("frost", "#90eaff"), ("solar", "#ffc365")
]:
    cape = Image.new("RGBA", (64, 32), "#19112b")
    d = ImageDraw.Draw(cape)
    for x in [1,12]:
        d.rectangle((x, 1, x+9, 16), fill="#201532", outline=color)
        d.polygon([(x+5,4), (x+7,8), (x+5,12), (x+3,8)], fill=color)
        d.line((x+2,14,x+7,14),fill=color)
    cape.save(capes / f"cape-{label}.png")
