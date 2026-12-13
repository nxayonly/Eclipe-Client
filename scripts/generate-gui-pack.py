import io
import json
import zipfile
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageOps

ROOT = Path(__file__).resolve().parent.parent
BG_PATH = ROOT / "public" / "backgrounds" / "eclipse.webp"
OUT_ZIP = ROOT / "src-tauri" / "resources" / "eclipe-eclipse-ui.zip"


def png_bytes(img: Image.Image) -> bytes:
    buf = io.BytesIO()
    img.save(buf, format="PNG", optimize=True)
    return buf.getvalue()


def make_square_cover(img: Image.Image, size: int) -> Image.Image:
    return ImageOps.fit(img.convert("RGB"), (size, size), method=Image.Resampling.LANCZOS)


def make_gradient(size: int, top: tuple[int, int, int], bottom: tuple[int, int, int]) -> Image.Image:
    grad = Image.new("RGB", (size, size))
    draw = ImageDraw.Draw(grad)
    for y in range(size):
        t = y / max(size - 1, 1)
        r = int(top[0] + (bottom[0] - top[0]) * t)
        g = int(top[1] + (bottom[1] - top[1]) * t)
        b = int(top[2] + (bottom[2] - top[2]) * t)
        draw.line([(0, y), (size, y)], fill=(r, g, b))
    return grad


def make_panorama_overlay(size: int = 256) -> Image.Image:
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    cx, cy = size / 2, size / 2
    max_d = (cx * cx + cy * cy) ** 0.5
    for y in range(size):
        for x in range(size):
            d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5 / max_d
            alpha = int(max(0, min(145, (d - 0.35) * 210)))
            draw.point((x, y), fill=(18, 6, 36, alpha))
    return img


def make_button_sprite(
    width: int,
    height: int,
    fill: tuple[int, int, int, int],
    border_outer: tuple[int, int, int, int],
    border_inner: tuple[int, int, int, int],
    sheen: tuple[int, int, int, int] | None = None,
) -> Image.Image:
    img = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    # Soft outer glow fill
    draw.rectangle([0, 0, width - 1, height - 1], fill=border_outer)
    draw.rectangle([1, 1, width - 2, height - 2], fill=border_inner)
    draw.rectangle([2, 2, width - 3, height - 3], fill=fill)
    if sheen:
        draw.line([(2, 2), (width - 3, 2)], fill=sheen)
        draw.line([(2, 3), (width - 3, 3)], fill=(sheen[0], sheen[1], sheen[2], sheen[3] // 3))
    return img


def make_nine_slice_mcmeta(width: int = 200, height: int = 20, border: int = 3) -> bytes:
    return json.dumps(
        {
            "gui": {
                "scaling": {
                    "type": "nine_slice",
                    "width": width,
                    "height": height,
                    "border": border,
                }
            }
        },
        indent=2,
    ).encode("utf-8")


def main() -> None:
    OUT_ZIP.parent.mkdir(parents=True, exist_ok=True)
    src = Image.open(BG_PATH).convert("RGB")

    # Build a rich eclipse panorama using the original artwork without harsh seams
    # Focus face 0 on the right-center where the eclipse sits
    w, h = src.size
    face_size = 1024
    eclipse_crop = src.crop((int(w * 0.28), 0, w, h))
    face_front = make_square_cover(eclipse_crop, face_size)
    face_side = make_square_cover(ImageOps.mirror(face_front), face_size)
    face_left = make_square_cover(src.crop((0, 0, int(w * 0.72), h)), face_size)
    face_back = make_square_cover(src, face_size)
    face_top = make_gradient(face_size, (7, 3, 18), (22, 8, 44)).filter(ImageFilter.GaussianBlur(1))
    face_bottom = make_gradient(face_size, (14, 5, 30), (5, 2, 12)).filter(ImageFilter.GaussianBlur(1))

    pack_mcmeta = json.dumps(
        {
            "pack": {
                "pack_format": 46,
                "supported_formats": [15, 99],
                "min_format": 15,
                "max_format": 99,
                "description": "§dEclipe Arcanum §7Eclipse GUI",
            }
        },
        indent=2,
    ).encode("utf-8")

    button_normal = make_button_sprite(
        200,
        20,
        fill=(22, 10, 44, 198),
        border_outer=(139, 92, 246, 245),
        border_inner=(192, 132, 252, 110),
        sheen=(216, 180, 254, 115),
    )
    button_hover = make_button_sprite(
        200,
        20,
        fill=(56, 20, 108, 226),
        border_outer=(216, 180, 254, 255),
        border_inner=(168, 85, 247, 210),
        sheen=(245, 208, 254, 190),
    )
    button_disabled = make_button_sprite(
        200,
        20,
        fill=(15, 11, 26, 170),
        border_outer=(76, 61, 107, 190),
        border_inner=(46, 36, 68, 120),
        sheen=None,
    )
    slider_track = make_button_sprite(
        200,
        20,
        fill=(14, 7, 28, 205),
        border_outer=(96, 56, 170, 210),
        border_inner=(36, 18, 68, 130),
        sheen=None,
    )
    slider_handle = make_button_sprite(
        8,
        20,
        fill=(139, 92, 246, 235),
        border_outer=(216, 180, 254, 255),
        border_inner=(168, 85, 247, 180),
        sheen=(255, 255, 255, 130),
    )
    slider_handle_hover = make_button_sprite(
        8,
        20,
        fill=(192, 132, 252, 250),
        border_outer=(245, 208, 254, 255),
        border_inner=(216, 180, 254, 230),
        sheen=(255, 255, 255, 200),
    )

    with zipfile.ZipFile(OUT_ZIP, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("pack.mcmeta", pack_mcmeta)
        zf.writestr("pack.png", png_bytes(make_square_cover(eclipse_crop, 128)))

        base_bg = "assets/minecraft/textures/gui/title/background"
        for idx, face in enumerate([face_front, face_side, face_back, face_left, face_top, face_bottom]):
            zf.writestr(f"{base_bg}/panorama_{idx}.png", png_bytes(face))
        zf.writestr(f"{base_bg}/panorama_overlay.png", png_bytes(make_panorama_overlay()))

        base_w = "assets/minecraft/textures/gui/sprites/widget"
        zf.writestr(f"{base_w}/button.png", png_bytes(button_normal))
        zf.writestr(f"{base_w}/button.png.mcmeta", make_nine_slice_mcmeta())
        zf.writestr(f"{base_w}/button_highlighted.png", png_bytes(button_hover))
        zf.writestr(f"{base_w}/button_highlighted.png.mcmeta", make_nine_slice_mcmeta())
        zf.writestr(f"{base_w}/button_disabled.png", png_bytes(button_disabled))
        zf.writestr(f"{base_w}/button_disabled.png.mcmeta", make_nine_slice_mcmeta())
        zf.writestr(f"{base_w}/slider.png", png_bytes(slider_track))
        zf.writestr(f"{base_w}/slider.png.mcmeta", make_nine_slice_mcmeta())
        zf.writestr(f"{base_w}/slider_highlighted.png", png_bytes(button_hover))
        zf.writestr(f"{base_w}/slider_highlighted.png.mcmeta", make_nine_slice_mcmeta())
        zf.writestr(f"{base_w}/slider_handle.png", png_bytes(slider_handle))
        zf.writestr(f"{base_w}/slider_handle.png.mcmeta", make_nine_slice_mcmeta(8, 20, 2))
        zf.writestr(f"{base_w}/slider_handle_highlighted.png", png_bytes(slider_handle_hover))
        zf.writestr(f"{base_w}/slider_handle_highlighted.png.mcmeta", make_nine_slice_mcmeta(8, 20, 2))

    print(f"Generated {OUT_ZIP} ({OUT_ZIP.stat().st_size:,} bytes)")


if __name__ == "__main__":
    main()
