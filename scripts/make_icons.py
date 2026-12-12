# Greenlight icon set from BRAND.lock: a teal box cut by a lime section plane, on a dark disc.
# Run: uv run --with pillow --with numpy --with scipy python scripts/make_icons.py .
import sys, json, numpy as np
from PIL import Image, ImageDraw
from scipy.ndimage import distance_transform_edt, gaussian_filter
app = sys.argv[1]; out = sys.argv[2] if len(sys.argv) > 2 else None
B = json.load(open(f"{app}/BRAND.lock"))
D, L = B["dark"], B["light"]
hexc = lambda h, a=255: tuple(int(h[i:i+2], 16) for i in (1, 3, 5)) + (a,)
S = 1024
def box(size, scale=1.0):
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    c, r = size / 2, size * 0.25 * scale
    h = r * 0.58
    top = [(c, c - r - h*0.15), (c + r, c - h*0.6 - h*0.15), (c, c - h*0.2 - h*0.15 + r*0.0), (c - r, c - h*0.6 - h*0.15)]
    # isometric cube points
    p = lambda x, y, z: (c + (x - z) * r * 0.87, c + (x + z) * r * 0.5 - y * r)
    A = [p(0,1,0), p(1,1,0), p(1,1,1), p(0,1,1)]   # top
    R = [p(1,1,0), p(1,0,0), p(1,0,1), p(1,1,1)]   # right
    F = [p(0,1,1), p(1,1,1), p(1,0,1), p(0,0,1)]   # front
    acc = hexc(D["accent"]); tint = hexc(L["accent"], 255)
    d.polygon([(x, y - r*0.5) for x, y in A], fill=hexc("#7FDCDC")); 
    d.polygon([(x, y - r*0.5) for x, y in R], fill=acc)
    d.polygon([(x, y - r*0.5) for x, y in F], fill=hexc("#1C8F8F"))
    # lime section plane through the box, slightly larger
    k = 1.25
    P = [p(0.5,-0.15*k,-0.2), p(0.5,1.15*k,-0.2), p(0.5,1.15*k,1.2), p(0.5,-0.15*k,1.2)]
    plane = Image.new("RGBA", im.size, (0, 0, 0, 0)); ImageDraw.Draw(plane).polygon([(x, y - r*0.5 - r*0.1) for x, y in P], fill=hexc(L["highlight"], 150), outline=hexc(L["highlight"]), width=max(2, size//170))
    return Image.alpha_composite(im, plane)
def disc(size):
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    g = np.linspace(0, 1, size)[:, None]
    a, b = np.array(hexc(D["surface"])[:3]), np.array(hexc(D["bg"])[:3])
    col = (a * (1 - g) + b * g).astype(np.uint8)
    rgb = np.repeat(col[:, None, :], size, axis=1).reshape(size, size, 3)
    mask = Image.new("L", (size, size), 0); ImageDraw.Draw(mask).ellipse([0, 0, size - 1, size - 1], fill=255)
    im = Image.fromarray(np.dstack([rgb[:, :, 0] if False else rgb[..., 0], rgb[..., 1], rgb[..., 2], np.array(mask)]).astype(np.uint8), "RGBA")
    return im
def sdf(layer):
    a = np.array(layer)[..., 3] > 40
    edge = np.minimum(distance_transform_edt(a), distance_transform_edt(~a))
    band = np.clip(1 - edge / 14, 0, 1) * 0.3
    v = (255 * (1 - gaussian_filter(band, 3))).astype(np.uint8)
    return Image.fromarray(np.dstack([v, v, v, np.full_like(v, 255)]), "RGBA")
res = f"{app}/app/src/main/res"
fg = box(S); bg = disc(S)
bg.save(f"{res}/drawable/icon_3d_layer_0.png"); fg.save(f"{res}/drawable/icon_3d_layer_1.png")
sdf(bg).save(f"{res}/drawable/icon_3d_sdf_0.png"); sdf(fg).save(f"{res}/drawable/icon_3d_sdf_1.png")
Image.alpha_composite(bg, fg).save(f"{res}/mipmap-xxxhdpi/ic_spatial_launcher.png")
F = 1424; full = Image.new("RGBA", (F, F), hexc(D["bg"])); full.alpha_composite(box(F, 0.72))
full.save(f"{res}/drawable/ic_launcher_foreground.png")
if out: Image.alpha_composite(bg, fg).resize((256, 256)).save(out)
print("ok")
