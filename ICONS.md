# Icons

App icons are Material Symbols Rounded, filled, weight 400, optical size 24, saved as the
Android XML from `google/material-design-icons` (`symbols/android/<name>/materialsymbolsrounded/<name>_fill1_24px.xml`)
as `res/drawable/ic_<name>.xml`. Nothing is drawn by hand. The one exception is an icon whose inner glyph changes or turns
while the shape around it stays still, which Material Symbols can't animate.

## Cut-out glyphs

- **Rules:** the shape is one drawable that never changes; each glyph is its own drawable on
  the same 960 canvas, filled where the glyph is a hole. The app draws the shape in its own
  layer and clears each glyph out of it (`BlendMode.DstOut`) by that glyph's opacity, so one
  glyph can fade into another, or turn, while the shape stays whole and still.
- **Glyphs:** the upload arrow and the check are exactly what Material Symbols Rounded
  `backup` and `cloud_done` cut from `cloud`. Sync is `sync` at weight 700 (weight 400 this
  small is under a pixel thick at 24 dp) at 0.425, centered on (480, 512), where the cloud is
  widest: turning, its reach (190) stays about 100 units inside the cloud's edge.
- **Icons:** Back up now: `ic_cloud` with `ic_cloud_glyph_upload`, `ic_cloud_glyph_sync`
  (turning while its run is at work) and `ic_cloud_glyph_done`.
- **Decisions:** `cloud_sync` (a small cloud with sync) is kept for a future cloud sync, so
  Back up now keeps the big cloud and puts the sync inside it. The sync turns in the app
  (rotation about (480, 512) while drawing), not as an AnimatedVectorDrawable.
- **Neighbors:** `ic_history`.

## Pipeline

`npm install paper`, put the Android XML of `cloud`, `backup`, `cloud_done` and `sync`
(`sync_wght700fill1_24px.xml` saved as `sync700.xml`) one folder up, then `node glyphs.mjs`.

```js
// Back up now's icon as one still cloud and three glyphs cut out of it: the upload arrow and
// the check are what Material's backup and cloud_done cut from the cloud; sync is the
// weight-700 sync at 0.425, centered on (480, 512), where the cloud is widest.
import paper from 'paper'; import fs from 'fs';
paper.setup(new paper.Size(960, 960));
const read = (f) => fs.readFileSync(f, 'utf8').match(/android:pathData="([^"]*)"/)[1];
const cloud = new paper.CompoundPath(read('../cloud.xml'));
const upload = cloud.subtract(new paper.CompoundPath(read('../backup.xml')));
const done = cloud.subtract(new paper.CompoundPath(read('../cloud_done.xml')));
const sync = new paper.CompoundPath(read('../sync700.xml'));
sync.scale(0.425, new paper.Point(480, 480)); sync.translate(new paper.Point(0, 32));
const out = { cloud, upload, done, sync };
// Each goes into res/drawable as ic_cloud, ic_cloud_glyph_upload, _sync and _done.
for (const [k, p] of Object.entries(out)) fs.writeFileSync(k + '.d', p.getPathData(null, 2));
```

## Launcher icon

- **Rules:** the 1024 px exports of `feather-icon-circles.html` are drawn as the circle a
  launcher shows, so the foreground and monochrome fill the middle two-thirds of the 108 dp
  adaptive layer: the 72 dp a launcher shows. The background is drawn from the preset over
  the whole layer, the tool's gradient carried past the square, so no edge is ever
  transparent and the circle shows exactly what the tool exports. The onboarding hero draws
  the 1024 px foreground itself, because the 432 px mipmap is soft at 160 dp.
  `ic_launcher-playstore.png` is that circle's square at 512 px, and the F-Droid icons and the
  READMEs' `.github/app-icon.png` are the same square with rounded corners (radius 114 of 512).
- **Settings:** preset v9.5 with Y offset −20 (the preset file has −25). The launcher's
  monochrome is the Two-Tone style with the back feather at 50%.
- **Vectors from the same artwork:** `ic_notification_icon` is the monochrome SVG in the Gap
  style at 32 px, and `ic_feather_two_tone` the Two-Tone one. Both crop to a 750 viewport
  centered on the feather (translate −169.5, −120), so moving the feather moves the crop with
  it. The outlines in `OnboardingScreen.kt` are the Two-Tone SVG's two paths.
- **Pipeline:** with Pillow, from the repo root, `python3 launcher_icon.py
  feather-preset-v9.5.json feather-icon-fg-1024.png feather-icon-monochrome-twotone-1024.png
  feather-icon-bg-1024.png`. The last file is optional: given the tool's background export,
  the script first checks that it draws the same 1024 px square.

```python
# Launcher icon layers: the foreground and monochrome exports centered in the 108 dp layer
# (1536 px for the tool's 1024), the background drawn from the preset over all of it.
import json, math, sys
from pathlib import Path
from PIL import Image, ImageDraw

preset = json.load(open(sys.argv[1]))['data']
fg, mono = (Image.open(p).convert('RGBA') for p in sys.argv[2:4])
assert preset['bgStyle'] == 'linear' and preset['bgGradSpace'] == 'oklch' and preset['showBgGrad']
assert not preset['bgSwap'] and not preset['showBloom']

def srgb_to_lin(c):
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4

def lin_to_srgb(c):
    c = min(1.0, max(0.0, c))
    return 12.92 * c if c <= 0.0031308 else 1.055 * c ** (1 / 2.4) - 0.055

def hex_to_oklab(h):
    r, g, b = (srgb_to_lin(int(h[i:i + 2], 16) / 255) for i in (1, 3, 5))
    l = math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    m = math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    s = math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    return (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)

def hex_to_oklch(h):
    L, a, b = hex_to_oklab(h)
    return L, math.hypot(a, b), math.degrees(math.atan2(b, a)) % 360

def oklab_to_lin(L, a, b):
    l = (L + 0.3963377774 * a + 0.2158037573 * b) ** 3
    m = (L - 0.1055613458 * a - 0.0638541728 * b) ** 3
    s = (L - 0.0894841775 * a - 1.2914855480 * b) ** 3
    return (4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s)

def oklab_to_rgb255(L, a, b):  # out of gamut: chroma halved toward the limit 12 times, as the tool does
    inside = lambda k: all(0 <= v <= 1 for v in oklab_to_lin(L, a * k, b * k))
    k = 1.0
    if not inside(k):
        lo, hi = 0.0, 1.0
        for _ in range(12):
            mid = (lo + hi) / 2
            lo, hi = (mid, hi) if inside(mid) else (lo, mid)
        k = lo
    return [lin_to_srgb(v) * 255 for v in oklab_to_lin(L, a * k, b * k)]

# renderBackdropCanvas: a 2048-step OKLCH gradient from trans blue to trans pink over bgColor.
L_bg, a_bg, b_bg = hex_to_oklab(preset['bgColor'])
_, c1, h1 = hex_to_oklch('#5bcffa')
_, c2, h2 = hex_to_oklch('#f5abb9')
chroma = preset['bgGradChroma']
L = L_bg + max(0, 0.20 - L_bg) * min(1, chroma) * 0.6
dark = max(0, min(1, (0.75 - L) / 0.50))
h1, h2 = (h1 + 28 * dark) % 360, (h2 - 22 * dark) % 360
dh = (h2 - h1 + 180) % 360 - 180
LUT = []
for i in range(2048):
    t = i / 2047
    c, h = (c1 + t * (c2 - c1)) * 0.34 * chroma, math.radians((h1 + t * dh) % 360)
    LUT.append(oklab_to_rgb255(L, a_bg + c * math.cos(h), b_bg + c * math.sin(h)))

def bayer(m):
    n = len(m)
    out = [[0] * 2 * n for _ in range(2 * n)]
    for y in range(n):
        for x in range(n):
            v = 4 * m[y][x]
            out[y][x], out[y][x + n], out[y + n][x], out[y + n][x + n] = v, v + 2, v + 3, v + 1
    return out
BAYER8 = [(v + 0.5) / 64 - 0.5 for row in bayer(bayer([[0, 2], [3, 1]])) for v in row]

def background(px, origin, extent):
    """px square whose pixels cover the tool's 1024 px square coordinates origin..origin+extent."""
    angle = math.radians(preset['bgGradAngle'])
    ux, uy = math.cos(angle), math.sin(angle)
    inv_span = 0.5 / max(1, 402 * (abs(ux) + abs(uy)))
    lift, dither = preset['bgTopLift'], preset['ditherLsb'] if preset['showDither'] else 0
    step, out = extent / px, bytearray()
    for j in range(px):
        y = origin + (j + 0.5) * step - 0.5
        la = lift * (1 - y / 1023)  # lighter toward the top, carried on past the square
        for i in range(px):
            x = origin + (i + 0.5) * step - 0.5
            t = min(1.0, max(0.0, 0.5 + ((x - 512) * ux + (y - 512) * uy) * inv_span)) * 2047
            i0 = int(t)
            i1, fr = min(i0 + 1, 2047), t - i0
            d = BAYER8[(j & 7) * 8 + (i & 7)] * dither  # 1 LSB of ordered dither before rounding
            for c0, c1_ in zip(LUT[i0], LUT[i1]):
                c = c0 + (c1_ - c0) * fr
                out.append(min(255, max(0, round(c + (255 - c) * la + d))))
    return Image.frombytes('RGB', (px, px), bytes(out))

if len(sys.argv) > 4:  # same pixels as the tool's background export, at most 1 level apart
    tool, ours = Image.open(sys.argv[4]).convert('RGB').tobytes(), background(1024, 0, 1024).tobytes()
    worst = max(abs(p - q) for p, q in zip(tool, ours))
    assert worst <= 1, f'background differs from the export by {worst} levels'

def centered(art):
    layer = Image.new('RGBA', (1536, 1536))
    layer.paste(art, (256, 256))
    return layer

res = Path('app/src/main/res')
for density, px in {'mdpi': 108, 'hdpi': 162, 'xhdpi': 216, 'xxhdpi': 324, 'xxxhdpi': 432}.items():
    folder = res / f'mipmap-{density}'
    background(px, -256, 1536).save(folder / 'ic_launcher_background.webp', lossless=True, method=6)
    for name, art in (('foreground', fg), ('monochrome', mono)):
        centered(art).resize((px, px), Image.LANCZOS).save(
            folder / f'ic_launcher_{name}.webp', lossless=True, method=6)
fg.save(res / 'drawable-nodpi' / 'onboarding_icon_foreground.webp', lossless=True, method=6)
shown = Image.alpha_composite(background(512, 0, 1024).convert('RGBA'), fg.resize((512, 512), Image.LANCZOS))
shown.save('app/src/main/ic_launcher-playstore.png')
corners = Image.new('L', (2048, 2048))
ImageDraw.Draw(corners).rounded_rectangle((0, 0, 2047, 2047), 456, fill=255)
shown.putalpha(corners.resize((512, 512), Image.LANCZOS))
for icon in [*Path('fastlane/metadata/android').glob('*/images/icon.png'), Path('.github/app-icon.png')]:
    shown.save(icon)
```
