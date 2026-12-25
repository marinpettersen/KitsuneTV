"""Hasilkan animasi layar pembuka (rubah melompat, huruf KitsuneTV tersusun) untuk Android dan desktop.

Satu tabel gerakan dipakai bersama: AnimatedVectorDrawable untuk HP dan TV, SVG + CSS untuk desktop/splash/index.html
dan frontend/bootscreen.html. Ubah angka di sini lalu jalankan `python tools/generate_splash_brand.py`; jangan edit hasilnya.

Kanvas 240x240, rubah mulai tepat di tengah (sama dengan bg_launch) lalu melompat ke atas. Bentuk huruf berasal dari
Inter ExtraBold (SIL OFL), sama dengan banner TV, jadi tidak perlu font terpasang.
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "android/app/src/main/res/drawable"
PAGES = [ROOT / "desktop/splash/index.html", ROOT / "frontend/bootscreen.html"]

CREAM, AMBER = "#F2F0EC", "#E8A25C"
LETTERS = [
    ("K", "M35.84 169H41.53V162.55L44.59 159.09L50.86 169H57.54L48.5 155.35L57.21 144.99H50.37L45.02 151.55C43.41 153.56 42.36 155.05 41.43 156.69L41.53 150.89V144.99H35.84Z"),
    ("i", "M59.86 169H65.48V150.99H59.86ZM62.66 148.87C64.27 148.87 65.58 147.67 65.58 146.17C65.58 144.67 64.27 143.46 62.66 143.46C61.06 143.46 59.76 144.67 59.76 146.17C59.76 147.67 61.06 148.87 62.66 148.87Z"),
    ("t", "M78.59 150.99H75.35V146.7H69.73V150.99H67.34V155.16H69.73V163.99C69.73 167.42 71.74 169.26 75.56 169.26C76.62 169.26 77.81 169.15 79.07 168.79L78.35 164.7C78.04 164.78 77.17 164.89 76.78 164.89C75.77 164.89 75.35 164.44 75.35 163.49V155.16H78.59Z"),
    ("s", "M88.73 169.34C93.65 169.34 97.18 166.95 97.18 163.25C97.18 160.64 95.45 159.06 91.87 158.38L88.43 157.74C86.88 157.43 86.4 156.87 86.4 156.14C86.4 155.22 87.46 154.63 88.81 154.63C90.33 154.63 91.36 155.34 91.7 156.54L96.66 155.75C96.03 152.66 93.23 150.76 88.72 150.76C83.88 150.76 80.79 152.89 80.79 156.48C80.79 159.24 82.56 160.99 86.12 161.67L89.26 162.28C90.76 162.59 91.47 163.05 91.47 163.89C91.47 164.81 90.52 165.39 88.94 165.39C87.02 165.39 86.01 164.58 85.56 163.02L80.34 163.84C80.97 167.29 84.12 169.34 88.73 169.34Z"),
    ("u", "M105.98 169.23C108.88 169.23 110.65 167.61 111.62 165.1L111.7 169H116.99V150.99H111.36V161.27C111.36 163.36 110.12 164.6 108.29 164.6C106.45 164.6 105.35 163.39 105.35 161.36V150.99H99.73V162.46C99.73 166.53 102.19 169.23 105.98 169.23Z"),
    ("n", "M125.99 158.72C125.99 156.62 127.23 155.38 129.06 155.38C130.9 155.38 132 156.59 132 158.62V169H137.62V157.53C137.62 153.45 135.15 150.76 131.38 150.76C128.47 150.76 126.7 152.37 125.74 154.87L125.65 150.99H120.36V169H125.99Z"),
    ("e", "M149.39 169.34C153.76 169.34 156.71 167.36 157.61 164.23L152.6 163.41C152.15 164.62 151 165.26 149.49 165.26C147.36 165.26 145.93 163.97 145.83 161.36H157.87V159.94C157.87 154 154.24 150.76 149.18 150.76C143.77 150.76 140.3 154.5 140.3 160.06C140.3 165.83 143.74 169.34 149.39 169.34ZM145.86 158.09C146.07 156.11 147.25 154.84 149.23 154.84C151.2 154.84 152.31 156.04 152.53 158.09Z"),
    ("T", "M159.7 149.63H166.96V169H172.63V149.63H179.9V144.99H159.7Z"),
    ("V", "M189.64 169H197.25L205.27 144.99H198.96L195.75 155.48C194.94 158.22 194.22 161.14 193.48 164.34C192.7 161.15 191.95 158.2 191.13 155.48L187.79 144.99H181.39Z"),
]
# Huruf muncul dari balik garis: bergantian dari bawah dan atas.
CLIP = "M0,140 H240 V170 H0 Z"
LETTER_START, LETTER_STEP, LETTER_MS, LETTER_SHIFT = 400, 50, 420, 36
LIFT = -45  # posisi akhir rubah terhadap tengah kanvas

EASE = {  # nama: (interpolator Android, padanan CSS)
    "lin": ("@android:interpolator/linear", "linear"),
    "out": ("@android:interpolator/linear_out_slow_in", "cubic-bezier(0,0,.2,1)"),
    "io": ("@android:interpolator/fast_out_slow_in", "cubic-bezier(.4,0,.2,1)"),
}

# bagian: (pivot, {properti: (jeda, durasi, berulang, [(ms, nilai, gerak menuju nilai ini)])})
MOTION = {
    "fox": ((120, 172), {
        "translateY": (0, 860, False, [(0, 0, "lin"), (180, 4, "out"), (520, LIFT - 9, "out"), (720, LIFT, "io"), (860, LIFT, "lin")]),
        "scaleY": (0, 860, False, [(0, 1, "lin"), (180, .88, "out"), (360, 1.08, "out"), (640, 1, "io"), (740, .96, "out"), (860, 1, "io")]),
        "scaleX": (0, 860, False, [(0, 1, "lin"), (180, 1.07, "out"), (360, .95, "out"), (640, 1, "io"), (740, 1.03, "out"), (860, 1, "io")]),
    }),
    "ear_left": ((102, 98), {
        "rotation": (0, 1000, False, [(0, 0, "lin"), (180, -9, "out"), (420, 5, "out"), (740, -6, "io"), (1000, 0, "io")]),
    }),
    "ear_right": ((138, 98), {
        "rotation": (0, 1000, False, [(0, 0, "lin"), (180, 9, "out"), (420, -5, "out"), (740, 6, "io"), (1000, 0, "io")]),
    }),
    # Selama backend masih disiapkan: berkedip dan menggerakkan satu telinga sekali tiap 4 detik.
    "ear_idle": ((138, 98), {
        "rotation": (1500, 4000, True, [(0, 0, "lin"), (2000, 0, "lin"), (2110, 9, "out"), (2220, -3, "io"), (2360, 0, "io"), (4000, 0, "lin")]),
    }),
    "eyes": ((120, 121), {
        "scaleY": (1500, 4000, True, [(0, 1, "lin"), (90, .08, "io"), (210, 1, "out"), (4000, 1, "lin")]),
    }),
}
for i in range(len(LETTERS)):
    MOTION[f"letter_{i}"] = ((0, 0), {
        "translateY": (LETTER_START + i * LETTER_STEP, LETTER_MS, False,
                       [(0, LETTER_SHIFT if i % 2 == 0 else -LETTER_SHIFT, "lin"), (LETTER_MS, 0, "out")]),
    })

# Rubah ic_kitsune_mark diperbesar 2x dengan pusat di (120, 120); telinga dipisah supaya bisa digerakkan.
EAR_L = [("M80,68 L104,92 L104,102 L75,102 Z", AMBER), ("M84,78 L100,94 L88,102 Z", "#B87A3E")]
EAR_R = [("M160,68 L136,92 L136,102 L165,102 Z", AMBER), ("M156,78 L140,94 L152,102 Z", "#B87A3E")]
HEAD = [("M76.31,92 L163.69,92 L168,120 L120,172 L72,120 Z", AMBER),
        ("M72,120 L100,128 L120,148 L140,128 L168,120 L120,172 Z", CREAM),
        ("M112,162 L128,162 L120,172 Z", "#17171A")]
EYES = [("M92,116 L108,122 L96,126 Z M148,116 L132,122 L144,126 Z", "#17171A")]


def tree():
    letters = [(f"letter_{i}", [(d, "accent" if ch in "TV" else CREAM)]) for i, (ch, d) in enumerate(LETTERS)]
    fox = ("fox", [("ear_left", EAR_L), ("ear_right", [("ear_idle", EAR_R)])] + HEAD + [("eyes", EYES)])
    return [("clip", letters), fox]


def num(v):
    return f"{v:.3f}".rstrip("0").rstrip(".")


# ---- Android ----
def android_nodes(nodes, animated, depth):
    pad, out = "    " * depth, []
    for name, body in nodes:
        if isinstance(body, str):
            color = "?attr/kitAccent" if body == "accent" else body
            out.append(f'{pad}<path android:fillColor="{color}" android:pathData="{name}" />')
            continue
        attrs = ""
        if name == "clip":
            out += [f"{pad}<group>", f'{pad}    <clip-path android:pathData="{CLIP}" />']
        else:
            (px, py), props = MOTION[name]
            if animated:
                attrs = f' android:name="{name}" android:pivotX="{num(px)}" android:pivotY="{num(py)}"'
                for p, (_, _, _, keys) in props.items():
                    if keys[0][1] != (1 if p.startswith("scale") else 0):
                        attrs += f' android:{p}="{num(keys[0][1])}"'
            elif name == "fox":
                attrs = f' android:translateY="{LIFT}"'
            out.append(f"{pad}<group{attrs}>")
        out += android_nodes(body, animated, depth + 1) + [f"{pad}</group>"]
    return out


def vector(animated, depth, extra=""):
    pad = "    " * depth
    return ([f'{pad}<vector{extra} android:width="@dimen/splash_brand" android:height="@dimen/splash_brand" '
             'android:viewportWidth="240" android:viewportHeight="240">']
            + android_nodes(tree(), animated, depth + 1) + [f"{pad}</vector>"])


def system_icon(path, fox_dp):
    """Ikon splash bawaan Android 12+: sistem menggambarnya 288dp, jadi rubah setinggi fox_dp butuh kanvas sebesar ini."""
    size = 288 * 104 / fox_dp
    shift = num(size / 2 - 120)
    out = ['<?xml version="1.0" encoding="utf-8"?>', "<!-- Dibuat oleh tools/generate_splash_brand.py; jangan diedit langsung. -->",
           '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="288dp" android:height="288dp" '
           f'android:viewportWidth="{num(size)}" android:viewportHeight="{num(size)}">',
           f'    <group android:translateX="{shift}" android:translateY="{shift}">']
    out += android_nodes(EAR_L + EAR_R + HEAD + EYES, False, 2) + ["    </group>", "</vector>"]
    path.write_text("\n".join(out) + "\n", encoding="utf-8", newline="\n")


def android():
    system_icon(RES / "splash_icon.xml", 104)  # splash_logo di values/dimens.xml
    system_icon(ROOT / "android/app/src/tv/res/drawable/splash_icon.xml", 136)  # splash_logo di tv/res/values/dimens.xml
    ns = ' xmlns:android="http://schemas.android.com/apk/res/android"'
    head = ['<?xml version="1.0" encoding="utf-8"?>', "<!-- Dibuat oleh tools/generate_splash_brand.py; jangan diedit langsung. -->"]
    (RES / "splash_brand.xml").write_text("\n".join(head + vector(False, 0, ns)) + "\n", encoding="utf-8", newline="\n")
    out = head + [f'<animated-vector{ns}', '    xmlns:aapt="http://schemas.android.com/aapt">', '    <aapt:attr name="android:drawable">']
    out += vector(True, 2) + ["    </aapt:attr>"]
    for name, (_, props) in MOTION.items():
        out += [f'    <target android:name="{name}">', '        <aapt:attr name="android:animation">', "            <set>"]
        for prop, (delay, dur, loop, keys) in props.items():
            rep = ' android:repeatCount="infinite"' if loop else ""
            out.append(f'                <objectAnimator android:startOffset="{delay}" android:duration="{dur}"{rep} android:interpolator="@android:interpolator/linear">')
            out.append(f'                    <propertyValuesHolder android:propertyName="{prop}" android:valueType="floatType">')
            for t, v, ease in keys:
                out.append(f'                        <keyframe android:fraction="{num(t / dur)}" android:value="{num(v)}" android:interpolator="{EASE[ease][0]}" />')
            out += ["                    </propertyValuesHolder>", "                </objectAnimator>"]
        out += ["            </set>", "        </aapt:attr>", "    </target>"]
    (RES / "avd_splash_brand.xml").write_text("\n".join(out + ["</animated-vector>"]) + "\n", encoding="utf-8", newline="\n")


# ---- Desktop ----
def css_value(prop, v):
    return {"translateY": f"translate:0 {num(v)}px", "rotation": f"rotate:{num(v)}deg",
            "scaleX": f"--sx:{num(v)}", "scaleY": f"--sy:{num(v)}"}[prop]


def css():
    out = ["@property --sx{syntax:'<number>';inherits:false;initial-value:1}", "@property --sy{syntax:'<number>';inherits:false;initial-value:1}",
           ".fox{translate:0 %dpx}" % LIFT]
    for name, ((px, py), props) in MOTION.items():
        anims = []
        for prop, (delay, dur, loop, keys) in props.items():
            key = f"{name}-{prop}".replace("_", "-")
            steps = []
            for i, (t, v, _) in enumerate(keys):
                nxt = f";animation-timing-function:{EASE[keys[i + 1][2]][1]}" if i + 1 < len(keys) else ""
                steps.append(f"{num(100 * t / dur)}%{{{css_value(prop, v)}{nxt}}}")
            out.append(f"@keyframes {key}{{{''.join(steps)}}}")
            anims.append(f"{key} {dur}ms {delay}ms {'infinite' if loop else 'both'}")
        scale = "scale:var(--sx) var(--sy);" if any(p.startswith("scale") for p in props) else ""
        out.append(f".{name.replace('_', '-')}{{transform-origin:{num(px)}px {num(py)}px;{scale}animation:{','.join(anims)}}}")
    out.append("@media (prefers-reduced-motion:reduce){.brand *{animation:none!important}}")
    return out


def svg_nodes(nodes, depth):
    pad, out = "  " * depth, []
    for name, body in nodes:
        if isinstance(body, str):
            out.append(f'{pad}<path fill="{AMBER if body == "accent" else body}" d="{name}"/>')
        else:
            attr = 'clip-path="url(#baris)"' if name == "clip" else f'class="{name.replace("_", "-")}"'
            out += [f"{pad}<g {attr}>"] + svg_nodes(body, depth + 1) + [f"{pad}</g>"]
    return out


def desktop():
    svg = ['      <svg viewBox="0 0 240 240" role="img" aria-label="KitsuneTV">', f'        <clipPath id="baris"><path d="{CLIP}"/></clipPath>']
    svg += svg_nodes(tree(), 4) + ["      </svg>"]
    for page in PAGES:
        s = page.read_text(encoding="utf-8")
        for a, b, body in (("/* splash:css */", "/* /splash:css */", ["    " + line for line in css()]),
                           ("<!-- splash:svg -->", "<!-- /splash:svg -->", svg)):
            s, n = re.subn(re.escape(a) + ".*?" + re.escape(b), lambda _: a + "\n" + "\n".join(body) + "\n" + b, s, flags=re.S)
            assert n == 1, f"{page}: penanda {a} tidak ditemukan"
        page.write_text(s, encoding="utf-8", newline="\n")


if __name__ == "__main__":
    android()
    desktop()
