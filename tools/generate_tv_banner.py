"""Regenerate the Apple-TV-inspired 看看电视 identity.
Usage: python tools/generate_tv_banner.py [Chinese font path]
Requires Pillow, fontTools and aggdraw. Chinese fonts are used locally only.
"""
from pathlib import Path
import sys
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.basePen import BasePen
from fontTools.pens.boundsPen import BoundsPen
from fontTools.svgLib.path import parse_path
import aggdraw

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app/src/main/res"
BRAND = ROOT / "docs/brand"
FONT = sys.argv[1] if len(sys.argv) > 1 else "C:/Windows/Fonts/msyh.ttc"
BG = "#141519"
ANDROID = "http://schemas.android.com/apk/res/android"
# A shared material in mark coordinates: color gathers at the lower edge,
# while the upper face stays pearl white. Every output uses these same stops.
IRIDESCENT = [(0, "#AB8BFA"), (0.22, "#8ABEFF"), (0.43, "#7EDDD5"),
              (0.60, "#D9EC94"), (0.72, "#FFBB80"), (0.86, "#FFA4B1"),
              (1, "#DEA0DD")]
PEARL = [(0, "#FFFFFF"), (0.28, "#FFFFFFFA"), (0.52, "#FFFFFFB3"),
         (0.76, "#FFFFFF3D"), (1, "#FFFFFF05")]
EDGE = [(0, "#FFFFFFDE"), (0.60, "#FFFFFF80"), (1, "#FFFFFF52")]
COLOR_AXIS = ((22, 54), (88, 54))
PEARL_AXIS = ((54, 39), (54, 70))
EDGE_AXIS = ((54, 38), (54, 70))
EDGE_WIDTH = 0.45
# Established, optically centered play + tv outlines, preserved as paths so
# regenerating the color material never substitutes a locally installed font.
MARK = 'M22.939794921875 38.549609375Q21.939794921875 37.949609375 21.939794921875 39.549609375V63.549609375Q21.939794921875 65.149609375 23.439794921875 64.249609375L41.439794921875 53.249609375000006Q42.939794921875 52.349609375 41.439794921875 51.449609375L22.939794921875 38.549609375ZM62.472509765625 69.28642578125Q60.845556640625 70.09990234375 58.189794921875 70.09990234375Q51.059912109375 70.09990234375 51.059912109375 63.25712890625V49.4041015625H46.968603515625V45.049609375H51.059912109375V39.37919921875L56.610693359375 37.80009765625V45.049609375H62.472509765625V49.4041015625H56.610693359375V61.6541015625Q56.610693359375 63.83134765625 57.400244140625 64.764453125Q58.189794921875 65.69755859375 60.032080078125 65.69755859375Q61.443701171875 65.69755859375 62.472509765625 64.88408203125V69.28642578125ZM87.760205078125 45.049609375 78.285595703125 69.549609375H72.280224609375L63.260205078125 45.049609375H69.289501953125L74.720654296875 62.18046875Q75.342724609375 64.07060546875 75.486279296875 65.4822265625H75.558056640625Q75.773388671875 63.71171875 76.227978515625 62.276171875L81.922314453125 45.049609375H87.760205078125Z'

def write(path, text):
    target = ROOT / path
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(text + "\n", encoding="utf-8")


def gradient_xml(colors, start, end, attr="fillColor"):
    def android_color(color):
        return "#" + color[7:] + color[1:7] if len(color) == 9 else color
    items = "".join(f'<item android:offset="{offset}" android:color="{android_color(color)}"/>' for offset, color in colors)
    return (f'<aapt:attr name="android:{attr}"><gradient android:type="linear" '
            f'android:startX="{start[0]}" android:startY="{start[1]}" '
            f'android:endX="{end[0]}" android:endY="{end[1]}">{items}</gradient></aapt:attr>')


def vector(scale, tile=False, mono=False):
    offset = 54 * (1-scale)
    background = ('<path android:pathData="M24,0 H84 Q108,0 108,24 V84 Q108,108 84,108 H24 Q0,108 0,84 V24 Q0,0 24,0 Z">'
                  + gradient_xml([(0, "#303135"), (0.56, "#16171B"), (1, "#07080B")], (0, 0), (0, 108))
                  + '</path>' if tile else "")
    paths = (f'<path android:fillColor="#F8F9FC" android:pathData="{MARK}"/>' if mono else
             f'<path android:pathData="{MARK}">{gradient_xml(IRIDESCENT, *COLOR_AXIS)}</path>\n'
             f'<path android:pathData="{MARK}">{gradient_xml(PEARL, *PEARL_AXIS)}</path>\n'
             f'<path android:fillColor="#00000000" android:strokeWidth="{EDGE_WIDTH}" android:strokeLineJoin="round" android:pathData="{MARK}">'
             f'{gradient_xml(EDGE, *EDGE_AXIS, attr="strokeColor")}</path>')
    return (f'<?xml version="1.0" encoding="utf-8"?>\n'
            f'<vector xmlns:android="{ANDROID}" xmlns:aapt="http://schemas.android.com/aapt" '
            'android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
            f'{background}<group android:scaleX="{scale}" android:scaleY="{scale}" '
            f'android:translateX="{offset:.4f}" android:translateY="{offset:.4f}">\n'
            f'{paths}\n</group>\n</vector>')


def svg_gradient(name, colors, start, end):
    stops = ''.join(f'<stop offset="{o}" stop-color="{c[:7]}" stop-opacity="{int(c[7:], 16)/255 if len(c) == 9 else 1}"/>' for o, c in colors)
    return (f'<linearGradient id="{name}" gradientUnits="userSpaceOnUse" '
            f'x1="{start[0]}" y1="{start[1]}" x2="{end[0]}" y2="{end[1]}">{stops}</linearGradient>')


def svg(mask="rounded", adaptive=False):
    # The system's visible adaptive window is 72 of its 108-unit viewport.
    scale = 0.68 * 108/72 if adaptive else 0.88
    offset = 54 * (1-scale)
    radius = 24 if mask == "rounded" else 0
    shape = ('<circle cx="54" cy="54" r="54"/>' if mask == "circle" else
             f'<rect width="108" height="108" rx="{radius}"/>')
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="1080" height="1080" viewBox="0 0 108 108">'
            '<title>看看电视</title><defs>'
            '<linearGradient id="bg" x2="0" y2="1"><stop stop-color="#303135"/>'
            '<stop offset="0.56" stop-color="#16171B"/><stop offset="1" stop-color="#07080B"/></linearGradient>'
            f'{svg_gradient("color", IRIDESCENT, *COLOR_AXIS)}'
            f'{svg_gradient("pearl", PEARL, *PEARL_AXIS)}'
            f'{svg_gradient("edge", EDGE, *EDGE_AXIS)}'
            f'<clipPath id="mask">{shape}</clipPath></defs>'
            f'<g clip-path="url(#mask)"><rect width="108" height="108" fill="url(#bg)"/>'
            f'<g transform="translate({offset} {offset}) scale({scale})">'
            f'<path d="{MARK}" fill="url(#color)"/>'
            f'<path d="{MARK}" fill="url(#pearl)"/>'
            f'<path d="{MARK}" fill="none" stroke="url(#edge)" stroke-width="{EDGE_WIDTH}" stroke-linejoin="round"/></g>'
            '</g></svg>')


def main():
    ImageFont.truetype(FONT, 32)
    BRAND.mkdir(parents=True, exist_ok=True)
    # Bitmap fallback keeps the same colors on Android 5/6, whose platform
    # VectorDrawable cannot render gradient fills. Android 7+ uses vectors.
    fallback = (f'<?xml version="1.0" encoding="utf-8"?>\n<bitmap xmlns:android="{ANDROID}" '
                'android:src="@drawable/ic_launcher_legacy" android:gravity="fill" android:filter="true"/>')
    write("app/src/main/res/drawable/ic_launcher.xml", fallback)
    write("app/src/main/res/mipmap-anydpi/ic_launcher.xml", fallback)
    write("app/src/main/res/drawable-v24/ic_launcher.xml", vector(0.88, tile=True))
    write("app/src/main/res/mipmap-anydpi-v24/ic_launcher.xml", vector(0.88, tile=True))
    write("app/src/main/res/drawable/ic_launcher_foreground.xml", vector(0.68))
    write("app/src/main/res/drawable/ic_launcher_monochrome.xml", vector(0.68, mono=True))
    write("app/src/main/res/drawable/ic_launcher_background.xml",
          f'<?xml version="1.0" encoding="utf-8"?>\n<shape xmlns:android="{ANDROID}" android:shape="rectangle">'
          '<gradient android:angle="270" android:startColor="#303135" android:centerColor="#16171B" android:endColor="#07080B"/></shape>')
    for api in [26, 33]:
        mono = '<monochrome android:drawable="@drawable/ic_launcher_monochrome"/>' if api == 33 else ''
        write(f"app/src/main/res/mipmap-anydpi-v{api}/ic_launcher.xml",
              f'<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="{ANDROID}">'
              '<background android:drawable="@drawable/ic_launcher_background"/>'
              f'<foreground android:drawable="@drawable/ic_launcher_foreground"/>{mono}</adaptive-icon>')
    write("app/src/main/res/values/branding.xml",
          f'<?xml version="1.0" encoding="utf-8"?>\n<resources><color name="launcher_background">{BG}</color></resources>')
    write("docs/brand/logo.svg", svg())
    for mask in ["rounded", "circle", "square"]:
        write(f"docs/brand/launcher-{mask}.svg", svg(mask, adaptive=True))
    render_outputs()
    print("Generated all Android icons, TV banner and brand previews.")


class RasterPen(BasePen):
    def __init__(self, path):
        super().__init__(None)
        self.path = path

    def _moveTo(self, point):
        self.path.moveto(*point)

    def _lineTo(self, point):
        self.path.lineto(*point)

    def _curveToOne(self, a, b, c):
        self.path.curveto(*a, *b, *c)

    def _closePath(self):
        self.path.close()


def ramp(size, stops, start=(0, 0), end=(0, 1)):
    from PIL import ImageColor
    # A small gradient is scaled up, keeping generation quick and deterministic.
    colors = [(o, ImageColor.getcolor(c, "RGBA")) for o, c in stops]
    # Project in pixel space so non-square TV banners match the vector material.
    ax, ay = start[0]*size[0], start[1]*size[1]
    dx, dy = (end[0]-start[0])*size[0], (end[1]-start[1])*size[1]
    length = dx*dx + dy*dy
    pixels = []
    for y in range(256):
        for x in range(256):
            t = max(0, min(1, ((x/255*size[0]-ax)*dx + (y/255*size[1]-ay)*dy)/length))
            for (lo, ca), (hi, cb) in zip(colors, colors[1:]):
                if lo <= t <= hi:
                    a = (t-lo)/(hi-lo)
                    pixels.append(tuple(round(u+(v-u)*a) for u, v in zip(ca, cb)))
                    break
    im = Image.new("RGBA", (256, 256))
    im.putdata(pixels)
    return im.resize(size, Image.Resampling.BICUBIC)


def mark_mask(size, scale, center=None, unit=None):
    mask = Image.new("L", size, 0)
    path = aggdraw.Path()
    unit = unit or size[0]/108*scale
    cx, cy = center or (size[0]/2, size[1]/2)
    pen = TransformPen(RasterPen(path), (unit, 0, 0, unit, cx-54*unit, cy-54*unit))
    parse_path(MARK, pen)
    ctx = aggdraw.Draw(mask)
    ctx.path(path, aggdraw.Brush("white"))
    ctx.flush()
    return mask


def paint_mark(canvas, scale, center=None, unit=None):
    unit = unit or canvas.width/108*scale
    cx, cy = center or (canvas.width/2, canvas.height/2)
    alpha = mark_mask(canvas.size, scale, center=(cx, cy), unit=unit)

    def layer(colors, axis, mask):
        points = [((cx+(x-54)*unit)/canvas.width, (cy+(y-54)*unit)/canvas.height) for x, y in axis]
        paint = ramp(canvas.size, colors, *points)
        paint.putalpha(ImageChops.multiply(paint.getchannel("A"), mask))
        canvas.alpha_composite(paint)

    layer(IRIDESCENT, COLOR_AXIS, alpha)
    layer(PEARL, PEARL_AXIS, alpha)
    radius = max(1, round(EDGE_WIDTH*unit/2))
    edge = ImageChops.subtract(alpha.filter(ImageFilter.MaxFilter(radius*2+1)),
                               alpha.filter(ImageFilter.MinFilter(radius*2+1)))
    layer(EDGE, EDGE_AXIS, edge)


def icon(size, mask="rounded", adaptive=False):
    ss = 3
    n = size*ss
    canvas = ramp((n, n), [(0, "#303135"), (0.56, "#16171B"), (1, "#07080B")])
    paint_mark(canvas, 0.68*108/72 if adaptive else 0.88)
    clip = Image.new("L", (n, n), 0)
    d = ImageDraw.Draw(clip)
    if mask == "circle":
        d.ellipse((0, 0, n-1, n-1), fill=255)
    else:
        d.rounded_rectangle((0, 0, n-1, n-1), radius=n*24/108 if mask == "rounded" else 0, fill=255)
    canvas.putalpha(clip)
    return canvas.resize((size, size), Image.Resampling.LANCZOS)


def render_outputs():
    icon(1024).save(BRAND / "logo.png")
    icon(320).save(BRAND / "logo-preview.png")
    (RES / "drawable-nodpi").mkdir(parents=True, exist_ok=True)
    icon(432).save(RES / "drawable-nodpi/ic_launcher_legacy.png")
    # The banner uses the same mark coordinates and material as the launcher.
    ss = 3
    banner = ramp((640*ss, 360*ss), [(0, "#26272C"), (1, "#08090C")])
    title_font = ImageFont.truetype(FONT, 32*ss)
    d = ImageDraw.Draw(banner)
    title_box = d.textbbox((320*ss, 258*ss), "看看电视", font=title_font, anchor="mm")
    bounds = BoundsPen(None)
    parse_path(MARK, bounds)
    block_top = min(145*ss + (bounds.bounds[1]-54)*2.9*ss, title_box[1])
    block_bottom = max(145*ss + (bounds.bounds[3]-54)*2.9*ss, title_box[3])
    block_shift = 180*ss - (block_top+block_bottom)/2
    paint_mark(banner, 1, center=(320*ss, 145*ss+block_shift), unit=2.9*ss)
    d = ImageDraw.Draw(banner)
    d.text((320*ss, 258*ss+block_shift), "看看电视", font=title_font,
           fill="#E7E8ED", anchor="mm")
    banner = banner.convert("RGB").resize((640, 360), Image.Resampling.LANCZOS)
    banner.save(RES / "drawable-nodpi/ic_tv_banner.png")
    sheet = Image.new("RGB", (1000, 640), "#F5F5F7")
    d = ImageDraw.Draw(sheet)
    title = ImageFont.truetype(FONT, 28)
    small = ImageFont.truetype(FONT, 17)
    d.text((42, 28), "看看电视", font=title, fill="#1D1D1F")
    d.text((780, 38), "图标与电视横幅", font=small, fill="#77777E")
    for x, shape, label in [(42, "rounded", "圆角图标"), (224, "circle", "圆形裁切"), (406, "square", "方形裁切")]:
        im = icon(144, shape, adaptive=True)
        sheet.paste(im, (x, 108), im)
        d.text((x, 268), label, font=small, fill="#6E6E73")
    d.text((654, 108), "桌面尺寸", font=small, fill="#6E6E73")
    for x, size in [(654, 48), (738, 32)]:
        im = icon(size, "circle", adaptive=True)
        sheet.paste(im, (x, 150), im)
    sheet.paste(banner.resize((480, 270), Image.Resampling.LANCZOS), (42, 330))
    d.text((570, 366), "石墨黑 · 珠光虹彩", font=title, fill="#1D1D1F")
    d.text((570, 415), "紫蓝、薄荷绿、粉橙渐变", font=small, fill="#6E6E73")
    d.text((570, 452), "与深色玻璃 UI 保持一致", font=small, fill="#6E6E73")
    sheet.save(BRAND / "preview.png")


if __name__ == "__main__":
    main()
