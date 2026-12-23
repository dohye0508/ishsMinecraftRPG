"""스킨 PNG 를 조립된 사람 모양으로 그려 미리보기 이미지를 만든다. (게임 없이 눈으로 확인하는 용도)

실행: python -I tools/npc-skins/render_preview.py [--pose=crouch|compact] <출력.png> <스킨.png> [스킨2.png ...]
필요: Pillow

스킨마다 두 줄: 정면, 3/4 앞, 옆, 뒷면, 3/4 뒤, 게임에서 몇 칸 떨어져 본 크기, 펼친 텍스처 /
머리 확대(정면, 양쪽 3/4)와 중간 크기 정면.
바깥 레이어는 마인크래프트처럼 조금 부풀려(머리 0.5, 나머지 0.25 픽셀) 그린다.
"""

import json
import math
import sys
from pathlib import Path

from PIL import Image, ImageDraw

# (이름, 스킨 부위 UV, 바깥 레이어 UV, 관절 기준 상자 최소 좌표, 크기 w h d, 바깥 레이어 부풀림)
# 좌표: X 는 화면 오른쪽(캐릭터의 왼쪽), Y 는 위, Z 는 앞(보는 사람 쪽). 발바닥이 Y=0.
BOXES = [
    ("head", (0, 0), (32, 0), (-4, 0, -4), (8, 8, 8), 0.5),
    ("body", (16, 16), (16, 32), (-4, -12, -2), (8, 12, 4), 0.25),
    ("right_arm", (40, 16), (40, 32), (-3, -10, -2), (4, 12, 4), 0.25),
    ("left_arm", (32, 48), (48, 48), (-1, -10, -2), (4, 12, 4), 0.25),
    ("right_leg", (0, 16), (0, 32), (-2, -12, -2), (4, 12, 4), 0.25),
    ("left_leg", (16, 48), (0, 48), (-2, -12, -2), (4, 12, 4), 0.25),
]

# 자세별 관절 위치와 앞으로 숙인 각도(라디안). 마인크래프트 HumanoidModel 의 값을 옮겼다.
POSES = {
    "stand": {
        "head": ((0, 24, 0), 0), "body": ((0, 24, 0), 0),
        "right_arm": ((-5, 22, 0), 0), "left_arm": ((5, 22, 0), 0),
        "right_leg": ((-1.9, 12, 0), 0), "left_leg": ((1.9, 12, 0), 0),
    },
    # 웅크리기(Shift): 머리와 몸이 내려오고 몸이 앞으로 숙여지며, 다리는 뒤로 빠진다
    "crouch": {
        "head": ((0, 19.8, 0), 0), "body": ((0, 20.8, 0), 0.5),
        "right_arm": ((-5, 18.8, 0), 0.4), "left_arm": ((5, 18.8, 0), 0.4),
        "right_leg": ((-1.9, 12, -4), 0), "left_leg": ((1.9, 12, -4), 0),
    },
}

SHADE = {"top": 1.0, "front": 0.93, "right": 0.8, "left": 0.8, "back": 0.86, "bottom": 0.62}
NORMAL = {"top": (0, 1, 0), "bottom": (0, -1, 0), "right": (-1, 0, 0), "left": (1, 0, 0),
          "front": (0, 0, 1), "back": (0, 0, -1)}


def face_uv(u, v, w, h, d):
    return {
        "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
        "left": (u + d + w, v + d, d, h), "back": (u + d + w + d, v + d, w, h),
    }


def face_frame(face, x0, y0, z0, x1, y1, z1):
    """면의 시작 꼭짓점, 텍스처 가로 방향 벡터(전체 길이), 세로 방향 벡터(전체 길이)."""
    return {
        "front": ((x0, y1, z1), (x1 - x0, 0, 0), (0, y0 - y1, 0)),
        "back": ((x1, y1, z0), (x0 - x1, 0, 0), (0, y0 - y1, 0)),
        "right": ((x0, y1, z0), (0, 0, z1 - z0), (0, y0 - y1, 0)),
        "left": ((x1, y1, z1), (0, 0, z0 - z1), (0, y0 - y1, 0)),
        "top": ((x0, y1, z0), (x1 - x0, 0, 0), (0, 0, z1 - z0)),
        "bottom": ((x0, y0, z1), (x1 - x0, 0, 0), (0, 0, z0 - z1)),
    }[face]


def rotate(p, yaw, pitch):
    x, y, z = p
    ca, sa = math.cos(yaw), math.sin(yaw)
    x, z = x * ca + z * sa, -x * sa + z * ca
    cb, sb = math.cos(pitch), math.sin(pitch)
    y, z = y * cb - z * sb, y * sb + z * cb
    return x, y, z


def lean(p, angle):
    """관절을 기준으로 앞으로 숙인다 (머리 쪽이 앞으로, 아래쪽이 뒤로)."""
    x, y, z = p
    c, s = math.cos(angle), math.sin(angle)
    return x, y * c - z * s, y * s + z * c


def compact_specs():
    """여섯 개의 머리 큐브로 만드는 교감 모형의 중심 좌표와 크기."""
    path = Path(__file__).resolve().parents[2] / "src/main/resources/vice-model.json"
    model = json.loads(path.read_text(encoding="utf-8"))
    ax, *arm = model["arm"]
    lx, *leg = model["leg"]
    return {
        "head": ("head", model["head"]),
        "body": ("body", model["body"]),
        "right_arm": ("arm", (-ax, *arm)),
        "left_arm": ("arm", (ax, *arm)),
        "right_leg": ("leg", (-lx, *leg)),
        "left_leg": ("leg", (lx, *leg)),
    }


def render(skin, yaw_deg, pitch_deg, scale, bg=(0, 0, 0, 0), boxes=BOXES, pose="stand"):
    yaw, pitch = math.radians(yaw_deg), math.radians(pitch_deg)
    quads = []
    compact = pose == "compact"
    specs = compact_specs() if compact else None
    for name, base_uv, over_uv, (bx, by, bz), (w, h, d), inflate in boxes:
        if compact:
            tex_part, (px, py, pz, width, height, part_depth) = specs[name]
            tex = skin[tex_part]
            uv_pairs = (((0, 0), 0.0), ((32, 0), 0.25))
            uw = uh = ud = 8
            angle = 0

            def place(p):
                x, y, z = p
                return rotate((px + x * width / 8, py + (y - 4) * height / 8, pz + z * part_depth / 8), yaw, pitch)
        else:
            tex = skin
            (px, py, pz), angle = POSES[pose][name]
            uv_pairs = ((base_uv, 0.0), (over_uv, inflate))
            uw, uh, ud = w, h, d

            def place(p):
                x, y, z = lean(p, angle)
                return rotate((x + px, y + py, z + pz), yaw, pitch)

        for uv, inf in uv_pairs:
            if compact:
                x0, y0, z0 = -4 - inf, -inf, -4 - inf
                x1, y1, z1 = 4 + inf, 8 + inf, 4 + inf
            else:
                x0, y0, z0 = bx - inf, by - inf, bz - inf
                x1, y1, z1 = bx + w + inf, by + h + inf, bz + d + inf
            for face, (fx, fy, fw, fh) in face_uv(uv[0], uv[1], uw, uh, ud).items():
                n = rotate(lean(NORMAL[face], angle), yaw, pitch)
                if n[2] <= 1e-6:
                    continue
                o, du, dv = face_frame(face, x0, y0, z0, x1, y1, z1)
                for j in range(fh):
                    for i in range(fw):
                        r, g, b, a = tex.getpixel((fx + i, fy + j))
                        if a < 128:
                            continue
                        corners = []
                        for ci, cj in ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1)):
                            p = tuple(o[k] + du[k] * ci / fw + dv[k] * cj / fh for k in range(3))
                            corners.append(place(p))
                        depth = sum(c[2] for c in corners) / 4 + (0.01 if inf else 0)
                        s = SHADE[face]
                        quads.append((depth, corners, (int(r * s), int(g * s), int(b * s), 255)))
    quads.sort(key=lambda q: q[0])
    xs = [c[0] for q in quads for c in q[1]]
    ys = [-c[1] for q in quads for c in q[1]]
    pad = 2
    minx, miny = min(xs) - pad, min(ys) - pad
    W, H = int((max(xs) - minx + pad) * scale), int((max(ys) - miny + pad) * scale)
    img = Image.new("RGBA", (W, H), bg)
    dr = ImageDraw.Draw(img)
    for _, corners, col in quads:
        pts = [((c[0] - minx) * scale, (-c[1] - miny) * scale) for c in corners]
        dr.polygon(pts, fill=col, outline=col)
    return img


def compact_skin(path):
    """교감 머리 스킨과 같은 폴더의 몸통 부품 스킨을 읽는다."""
    path = Path(path)
    def open_part(name):
        return Image.open(path.with_name(name)).convert("RGBA")
    return {
        "head": Image.open(path).convert("RGBA"),
        "body": open_part("vice_body.png"),
        "arm": open_part("vice_arm.png"),
        "leg": open_part("vice_leg.png"),
    }


def sheet(paths, out, pose="stand"):
    bg = (196, 214, 232, 255)
    rows = []
    for p in paths:
        skin = compact_skin(p) if pose == "compact" else Image.open(p).convert("RGBA")
        flat = skin["head"] if isinstance(skin, dict) else skin
        views = [render(skin, 0, 0, 10, pose=pose), render(skin, 35, 18, 10, pose=pose),
                 render(skin, 90, 0, 10, pose=pose), render(skin, 180, 0, 10, pose=pose),
                 render(skin, 215, 18, 10, pose=pose), render(skin, 25, 10, 3, pose=pose),
                 flat.resize((256, 256), Image.NEAREST)]
        rows.append([render(skin, 0, 0, 28, boxes=BOXES[:1], pose=pose),
                     render(skin, 30, 15, 28, boxes=BOXES[:1], pose=pose),
                     render(skin, -30, 15, 28, boxes=BOXES[:1], pose=pose),
                     render(skin, 0, 0, 6, pose=pose)])
        rows.append(views)
    gap = 24
    width = max(sum(v.width for v in r) + gap * (len(r) + 1) for r in rows)
    height = sum(max(v.height for v in r) for r in rows) + gap * (len(rows) + 1)
    img = Image.new("RGBA", (width, height), bg)
    y = gap
    for r in rows:
        x = gap
        rh = max(v.height for v in r)
        for v in r:
            img.alpha_composite(v, (x, y + rh - v.height))
            x += v.width + gap
        y += rh + gap
    img.save(out)
    print(out)


if __name__ == "__main__":
    args = sys.argv[1:]
    chosen = "stand"
    if args and args[0].startswith("--pose="):
        chosen = args.pop(0).split("=", 1)[1]
    sheet(args[1:], args[0], chosen)
