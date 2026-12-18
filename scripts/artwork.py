"""Generate the original launcher icon."""
from pathlib import Path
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
