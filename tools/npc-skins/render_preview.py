"""스킨 PNG 를 조립된 사람 모양으로 그려 미리보기 이미지를 만든다. (게임 없이 눈으로 확인하는 용도)

실행: python -I tools/npc-skins/render_preview.py <출력.png> <스킨.png> [스킨2.png ...]
필요: Pillow

스킨마다 두 줄: 정면, 3/4 앞, 뒷면, 3/4 뒤, 게임에서 몇 칸 떨어져 본 크기, 펼친 텍스처 /
머리 확대(정면, 양쪽 3/4)와 중간 크기 정면.
바깥 레이어는 마인크래프트처럼 조금 부풀려(머리 0.5, 나머지 0.25 픽셀) 그린다.
"""

import math
import sys

from PIL import Image, ImageDraw

# (스킨 부위 UV, 바깥 레이어 UV, 상자 최소 좌표, 크기 w h d, 바깥 레이어 부풀림)
# 좌표: X 는 화면 오른쪽(캐릭터의 왼쪽), Y 는 위, Z 는 앞(보는 사람 쪽)
BOXES = [
    ((0, 0), (32, 0), (0, 24, -2), (8, 8, 8), 0.5),      # 머리
    ((16, 16), (16, 32), (0, 12, 0), (8, 12, 4), 0.25),  # 몸
    ((40, 16), (40, 32), (-4, 12, 0), (4, 12, 4), 0.25),  # 오른팔
    ((32, 48), (48, 48), (8, 12, 0), (4, 12, 4), 0.25),  # 왼팔
    ((0, 16), (0, 32), (0, 0, 0), (4, 12, 4), 0.25),     # 오른다리
    ((16, 48), (0, 48), (4, 0, 0), (4, 12, 4), 0.25),    # 왼다리
]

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


def render(skin, yaw_deg, pitch_deg, scale, bg=(0, 0, 0, 0), boxes=BOXES):
    yaw, pitch = math.radians(yaw_deg), math.radians(pitch_deg)
    quads = []
    for base_uv, over_uv, (bx, by, bz), (w, h, d), inflate in boxes:
        for uv, inf in ((base_uv, 0.0), (over_uv, inflate)):
            x0, y0, z0 = bx - inf, by - inf, bz - inf
            x1, y1, z1 = bx + w + inf, by + h + inf, bz + d + inf
            for face, (fx, fy, fw, fh) in face_uv(uv[0], uv[1], w, h, d).items():
                n = rotate(NORMAL[face], yaw, pitch)
                if n[2] <= 1e-6:
                    continue
                o, du, dv = face_frame(face, x0, y0, z0, x1, y1, z1)
                for j in range(fh):
                    for i in range(fw):
                        r, g, b, a = skin.getpixel((fx + i, fy + j))
                        if a < 128:
                            continue
                        corners = []
                        for ci, cj in ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1)):
                            p = tuple(o[k] + du[k] * ci / fw + dv[k] * cj / fh for k in range(3))
                            corners.append(rotate(p, yaw, pitch))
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


def sheet(paths, out):
    bg = (196, 214, 232, 255)
    rows = []
    for p in paths:
        skin = Image.open(p).convert("RGBA")
        views = [render(skin, 0, 0, 10), render(skin, 35, 18, 10), render(skin, 180, 0, 10),
                 render(skin, 215, 18, 10), render(skin, 25, 10, 3), skin.resize((256, 256), Image.NEAREST)]
        rows.append([render(skin, 0, 0, 28, boxes=BOXES[:1]), render(skin, 30, 15, 28, boxes=BOXES[:1]),
                     render(skin, -30, 15, 28, boxes=BOXES[:1]), render(skin, 0, 0, 6)])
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
    sheet(sys.argv[2:], sys.argv[1])
