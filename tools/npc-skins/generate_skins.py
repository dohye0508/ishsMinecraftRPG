"""교장선생님·교감선생님 NPC 스킨(64x64, 클래식 4px 팔)을 픽셀 단위로 그려 PNG 로 저장한다.

실행: python -I tools/npc-skins/generate_skins.py [출력 폴더]   (기본: 이 스크립트가 있는 폴더)
필요: Pillow

그림은 글자 격자(한 글자 = 한 픽셀)로 적는다. 팔레트의 글자 뜻은 아래 PALETTES 참고.
'.' 은 투명 (바깥 레이어에서 안쪽 레이어가 보이게 할 때).

UV 방향 규칙 (마인크래프트 기준)
  - right 면: 캐릭터의 오른쪽 옆면. 왼쪽 열이 뒤, 오른쪽 열이 앞.
  - left 면 : 캐릭터의 왼쪽 옆면. 왼쪽 열이 앞, 오른쪽 열이 뒤.
  - front 면: 왼쪽 열이 캐릭터의 오른쪽 (정면에서 보면 화면 왼쪽).
  - back 면 : 왼쪽 열이 캐릭터의 왼쪽.
  - top 면  : 위쪽 행이 뒤, 아래쪽 행이 앞.
"""

import sys
from pathlib import Path

from PIL import Image

# 부위: (u, v, 너비 w, 높이 h, 깊이 d)
PARTS = {
    "head": (0, 0, 8, 8, 8),
    "hat": (32, 0, 8, 8, 8),
    "body": (16, 16, 8, 12, 4),
    "jacket": (16, 32, 8, 12, 4),
    "right_arm": (40, 16, 4, 12, 4),
    "right_sleeve": (40, 32, 4, 12, 4),
    "left_arm": (32, 48, 4, 12, 4),
    "left_sleeve": (48, 48, 4, 12, 4),
    "right_leg": (0, 16, 4, 12, 4),
    "right_pants": (0, 32, 4, 12, 4),
    "left_leg": (16, 48, 4, 12, 4),
    "left_pants": (0, 48, 4, 12, 4),
}

FACES = ("top", "bottom", "right", "front", "left", "back")


def face_rect(part, face):
    """면의 (x, y, 너비, 높이)."""
    u, v, w, h, d = PARTS[part]
    return {
        "top": (u + d, v, w, d),
        "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h),
        "front": (u + d, v + d, w, h),
        "left": (u + d + w, v + d, d, h),
        "back": (u + d + w + d, v + d, w, h),
    }[face]


class Skin:
    def __init__(self, palette):
        self.img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
        self.palette = palette

    def color(self, ch):
        if ch == ".":
            return (0, 0, 0, 0)
        return (*self.palette[ch], 255)

    def grid(self, part, face, rows):
        """글자 격자로 면 하나를 칠한다. 공백은 무시한다 ('a b c' 처럼 띄어 써도 된다)."""
        x0, y0, w, h = face_rect(part, face)
        rows = [r.replace(" ", "") for r in rows]
        if len(rows) != h or any(len(r) != w for r in rows):
            raise ValueError(f"{part}.{face}: {w}x{h} 격자가 필요한데 {[len(r) for r in rows]} 가 들어왔다")
        for j, r in enumerate(rows):
            for i, ch in enumerate(r):
                self.img.putpixel((x0 + i, y0 + j), self.color(ch))

    def fill(self, part, face, fn):
        """fn(i, j, w, h) -> 팔레트 글자. 넓은 면을 규칙으로 칠할 때 쓴다."""
        x0, y0, w, h = face_rect(part, face)
        for j in range(h):
            for i in range(w):
                self.img.putpixel((x0 + i, y0 + j), self.color(fn(i, j, w, h)))

    def mirror(self, src, dst):
        """한쪽 팔/다리/옆머리를 좌우 반전해 반대쪽에 복사한다 (right <-> left 면도 바꾼다)."""
        for face in FACES:
            sface = {"right": "left", "left": "right"}.get(face, face)
            sx, sy, w, h = face_rect(src, sface)
            dx, dy, _, _ = face_rect(dst, face)
            region = self.img.crop((sx, sy, sx + w, sy + h)).transpose(Image.FLIP_LEFT_RIGHT)
            self.img.paste(region, (dx, dy))

    def mirror_face(self, part, src_face, dst_face):
        sx, sy, w, h = face_rect(part, src_face)
        dx, dy, _, _ = face_rect(part, dst_face)
        region = self.img.crop((sx, sy, sx + w, sy + h)).transpose(Image.FLIP_LEFT_RIGHT)
        self.img.paste(region, (dx, dy))


def flip(rows):
    """격자를 좌우로 뒤집는다."""
    return [r.replace(" ", "")[::-1] for r in rows]


# ---------------------------------------------------------------------------
# 팔레트. 두 사람이 같은 글자를 쓰고 색만 다르다.
#   머리카락  x 가장 어두움, h 기본, H 중간, k 밝은 결
#   피부      S 밝은 면, s 기본, d 그늘, D 깊은 그늘
#   얼굴      w 흰자, e 눈동자, b 눈썹, m 입술, M 입술 선
#   안경      g 테, G 테의 빛 반사
#   겉옷      j 기본, J 밝은 면(라펠), q 그늘, K 단추
#   속옷      c 기본, C 그늘, v 밝은 면 (교장: 하늘색 셔츠 / 교감: 회색 니트 깃)
#   바지·신발 p 기본, P 그늘, o 신발, O 신발 광택
# ---------------------------------------------------------------------------
PALETTES = {
    "principal": {
        "x": (14, 14, 16), "h": (25, 25, 28), "H": (40, 39, 44), "k": (60, 58, 64),
        "S": (238, 199, 164), "s": (224, 179, 142), "d": (201, 152, 116), "D": (168, 120, 90),
        "w": (222, 214, 204), "e": (50, 34, 28), "b": (44, 34, 30),
        "m": (204, 144, 120), "M": (176, 112, 94),
        "g": (62, 38, 29), "G": (104, 66, 48),
        "j": (33, 41, 68), "J": (50, 61, 97), "q": (21, 27, 47), "K": (14, 17, 28),
        "c": (178, 205, 233), "C": (143, 172, 208), "v": (214, 230, 246),
        "p": (31, 37, 60), "P": (21, 26, 43), "o": (32, 25, 23), "O": (62, 48, 42),
    },
    "vice_principal": {
        "x": (16, 14, 14), "h": (30, 27, 26), "H": (46, 42, 40), "k": (72, 66, 62),
        "S": (243, 210, 184), "s": (229, 189, 160), "d": (207, 162, 133), "D": (175, 129, 104),
        "r": (181, 116, 91),
        "w": (250, 237, 214), "e": (54, 37, 21), "b": (40, 33, 30),
        "m": (210, 152, 130), "M": (151, 87, 73),
        "g": (101, 79, 66), "G": (164, 132, 105),
        "j": (50, 48, 48), "J": (68, 65, 65), "q": (35, 33, 33), "K": (24, 22, 22),
        "c": (84, 84, 90), "C": (64, 64, 70), "v": (104, 104, 110),
        "p": (44, 43, 46), "P": (31, 30, 33), "o": (24, 22, 22), "O": (52, 47, 44),
    },
}


# ---------------------------------------------------------------------------
# 얼굴과 머리 모양: 사람마다 다르다
# ---------------------------------------------------------------------------
HEADS = {
    # 교장: 옆으로 넘긴 짧은 검은 머리(가르마는 캐릭터 오른쪽, 앞머리는 화면 오른쪽으로 흐름),
    #       윗테가 굵은 갈색 사각 뿔테, 갸름한 얼굴, 옅은 미소
    "principal": {
        "front": [
            "h h h h h h h h",
            "h H h h h h H h",
            "h S S S S s h h",
            "d b b s s b b d",
            "d w e s s e w d",
            "d s s S d s s d",
            "d s d M M d s d",
            "D d s S S s d D",
        ],
        "hat_front": [
            "h h H H H h h h",
            "h H h H h H k h",
            ". . . . . h k h",
            ". g g . . g g .",
            "g . . g g . . g",
            ". . . . . . . .",
            ". . . . . . . .",
            ". . . . . . . .",
        ],
        # 가르마(2열)에서 캐릭터 왼쪽(오른쪽 열)으로 넘긴 결
        "hat_top": [
            "h h h h h h h h",
            "h h h h h h h h",
            "h h H h h h h h",
            "h H k H h h h h",
            "h H k h H h h h",
            "h h k H h H h h",
            "h H k h H h H h",
            "h h H H h H h h",
        ],
    },
    # 교감: 숱이 많은 짧은 어두운 머리(앞머리는 화면 왼쪽으로), 얇은 금속 사각테,
    #       둥글고 넓은 얼굴, 온화한 표정
    "vice_principal": {
        "front": [
            "hhhhhhhh",
            "hHhhsssh",
            "dbbSSbbd",
            "sweSSews",
            "sSSddSSs",
            "msrssrsm",
            "dsMMMMsd",
            "DdsSSsdD",
        ],
        "hat_front": [
            "hhHHhhhh",
            "hHkHhhHh",
            ".gg..gg.",
            "g..gg..g",
            ".GG..GG.",
            "sS....Ss",
            ".s....s.",
            "........",
        ],
        # 가르마(5열)에서 캐릭터 오른쪽(왼쪽 열)으로 넘긴 결
        "hat_top": [
            "h h h h h h h h",
            "h h h h h h h h",
            "h h h h h H h h",
            "h h h h H k H h",
            "h h h H h k H h",
            "h h H h H k h h",
            "h H h H h k H h",
            "h h H h H H h h",
        ],
    },
}

# 옆머리(오른쪽 면, 왼쪽 열이 뒤). 귀는 x=3~4, 안경다리는 바깥 레이어 3행.
HEAD_RIGHT = [
    "x h h h h h h h",
    "h h H h h h h h",
    "h H h h h h h h",
    "h h h d D h s s",
    "x h h D d s s S",
    "h h d d d s s s",
    "h d s s s s s d",
    "d d s s s s d D",
]
HAT_RIGHT = {
    "principal": [
        "h h H h H H h h",
        "h H h h h H H h",
        "h h H h h . . .",
        "h h . . . g g g",
        "h . . . . . . .",
        ". . . . . . . .",
        ". . . . . . . .",
        ". . . . . . . .",
    ],
    # 교감은 머리숱이 많아 귀 위까지 덮는다
    "vice_principal": [
        "h h H H h H H h",
        "h H h h H h H h",
        "h H h h H g g g",
        "h h h H . . . .",
        "h h . . . . . .",
        "h . . . . . s s",
        ". . . . . . . s",
        ". . . . . . . .",
    ],
}
HEAD_BACK = [
    "h h h h h h h h",
    "h h H h h H h h",
    "h h H h h H h h",
    "h H h h h h H h",
    "h h h h h h h h",
    "h h h h h h h h",
    "d h h h h h h d",
    "d d d d d d d d",
]
HAT_BACK = [
    "h h H H H H h h",
    "h H h H H h H h",
    "h h H h h H h h",
    "h H h h h h H h",
    "x h h h h h h x",
    ". x h h h h x .",
    ". . . . . . . .",
    ". . . . . . . .",
]

# 몸 앞면: 겉옷 V 자 사이로 속옷(셔츠/니트 깃)이 보인다. 6행에 단추, 9행에 주머니 덮개.
BODY_FRONT = [
    "q j v c c v j q",
    "j J c c c c J j",
    "j j J c c J j j",
    "j j J c c J j j",
    "j j J C C J j j",
    "j j j J q j j j",
    "j j j j K j j j",
    "j j j j q j j j",
    "j j j j q j j j",
    "q q j j q j q q",
    "j j j j q j j j",
    "q j j q q j j q",
]
# 교감의 작은 몸통 앞면: 라펠이 넓고 단추가 안쪽에 들어간 재킷
VICE_FRONT = [
    "qJvccvJq",
    "jJvccvJj",
    "jJccccJj",
    "jjJccJjj",
    "jjJCCJjj",
    "jjjJqjjj",
    "jJJjKJJj",
    "jJjjqjJj",
    "jjjjqjjj",
    "qqjjKjqq",
    "jjjjqjjj",
    "qjjqqjjq",
]

# 머리 크기 텍스처에 실린 각 몸통 부품의 앞면
MODEL_FRONTS = {
    "body": [
        "qJvccvJq",
        "jJccccJj",
        "jjJccJjj",
        "jJJCCJJj",
        "jJjJKjJj",
        "jJJjqJJj",
        "qqjjKjqq",
        "qjjqqjjq",
    ],
    "arm": [
        "jJJJJJJj",
        "qjjjjjjq",
        "qjJjjJjq",
        "qjjjjjjq",
        "qjjjjjjq",
        "qqqqqqqq",
        "CccccccC",
        "dssSSssd",
    ],
    "leg": [
        "PppppppP",
        "PppppppP",
        "PppppppP",
        "PppppppP",
        "PppppppP",
        "PPppppPP",
        "oooooooo",
        "oOOooOOo",
    ],
}

# 앞면의 소매·소맷부리·손과 바지·신발 높이에 맞춘 부품별 옆면과 뒷면
MODEL_VERTICALS = {
    "body": {
        "side": [
            "qjjjjjjj",
            "qjjjjjjj",
            "qjjjjjjj",
            "qjjjjjjj",
            "qjjjjjjj",
            "qjjjjjjj",
            "qqjjjjqq",
            "qqqqqqqq",
        ],
        "back": [
            "qJJJJJJq",
            "jjjjjjjj",
            "jJjjjjJj",
            "jjjjjjjj",
            "jjjqqjjj",
            "jjjqqjjj",
            "qjjqqjjq",
            "qjjqqjjq",
        ],
    },
    "arm": {
        "side": [
            "jJJJJJJj",
            "qjjjjjjj",
            "qjJjjJjj",
            "qjjjjjjj",
            "qjjjjjjj",
            "qqqqqqqq",
            "Cccccccc",
            "dssssssd",
        ],
        "back": [
            "jJJJJJJj",
            "qjjjjjjq",
            "qjjjjjjq",
            "qjjjjjjq",
            "qjjjjjjq",
            "qqqqqqqq",
            "CccccccC",
            "dssssssd",
        ],
    },
    "leg": {
        "side": [
            "PppppppP",
            "PppppppP",
            "PppppppP",
            "PppppppP",
            "PppppppP",
            "PPppppPP",
            "oooooooo",
            "oooooOOo",
        ],
        "back": [
            "PppppppP",
            "PppppppP",
            "PppppppP",
            "PppppppP",
            "PppppppP",
            "PPppppPP",
            "oooooooo",
            "oooooooo",
        ],
    },
}

BODY_BACK = [
    "q J J J J J J q",
    "j j j j j j j j",
    "j J j j j j J j",
    "j j j j j j j j",
    "j j j j j j j j",
    "j j j j j j j j",
    "j j j j j j j j",
    "j j j q q j j j",
    "j j j q q j j j",
    "j j j q q j j j",
    "j j j q q j j j",
    "q j j q q j j q",
]

# 오른팔 앞면: 0~8행 소매, 9행 셔츠 소맷부리, 10~11행 손
ARM_FRONT = [
    "J j j q",
    "j j j q",
    "j j j q",
    "j j j q",
    "j j j q",
    "j j j q",
    "j j j q",
    "j j j q",
    "q q q q",
    "c c c C",
    "S s s d",
    "s s d d",
]
ARM_OUTER = [  # 오른팔의 오른쪽(바깥) 면: 왼쪽 열이 뒤
    "q j j J",
    "q j j j",
    "q j j j",
    "q j j j",
    "q j j j",
    "q j j j",
    "q j j j",
    "q j j j",
    "q q q q",
    "C c c c",
    "d s s s",
    "d d s s",
]
ARM_INNER = [  # 오른팔의 왼쪽(안쪽) 면: 몸에 가려 거의 보이지 않는다
    "q q q q",
] * 8 + ["q q q q", "C C C C", "d d d d", "D d d D"]
ARM_BACK = [
    "q j j q",
] * 8 + ["q q q q", "C c c C", "d s s d", "d d d d"]

LEG_FRONT = [
    "p p P p",
    "p p P p",
    "p p P p",
    "p p P p",
    "p p P p",
    "p p P p",
    "p p P p",
    "p p P p",
    "p p P p",
    "P p P P",
    "o o o o",
    "o O O o",
]
LEG_SIDE = ["P p p p"] * 9 + ["P P p p", "o o o o", "o o O o"]
LEG_BACK = ["p P P p"] * 9 + ["P P P P", "o o o o", "o o o o"]


def jacket_only(rows):
    """겉옷 레이어용: 속옷(c, C, v)과 피부 자리는 비워서 안쪽 레이어가 보이게 한다."""
    out = []
    for r in rows:
        r = r.replace(" ", "")
        out.append("".join("." if ch in "cCvsSdD" else ch for ch in r))
    return out


def build(who):
    sk = Skin(PALETTES[who])
    head = HEADS[who]

    # ---- 머리 (안쪽)
    sk.grid("head", "front", head["front"])
    sk.grid("head", "right", HEAD_RIGHT)
    sk.grid("head", "left", flip(HEAD_RIGHT))
    sk.grid("head", "back", HEAD_BACK)
    sk.fill("head", "top", lambda i, j, w, h: "h")
    if who == "vice_principal":
        # 교감 아래면의 앞뒤 머리카락 방향을 바로잡는다
        sk.fill("head", "bottom", lambda i, j, w, h: "h" if j < 2 else "d")
    else:
        sk.fill("head", "bottom", lambda i, j, w, h: "h" if j >= 6 else "d")

    # ---- 머리 (바깥 레이어: 머리 숱, 안경)
    sk.grid("hat", "front", head["hat_front"])
    sk.grid("hat", "right", HAT_RIGHT[who])
    sk.grid("hat", "left", flip(HAT_RIGHT[who]))
    sk.grid("hat", "back", HAT_BACK)
    sk.grid("hat", "top", head["hat_top"])
    sk.fill("hat", "bottom", lambda i, j, w, h: ".")

    # ---- 몸
    body_front = VICE_FRONT if who == "vice_principal" else BODY_FRONT
    sk.grid("body", "front", body_front)
    sk.grid("body", "back", BODY_BACK)
    sk.fill("body", "right", lambda i, j, w, h: "q" if i == 0 or j == h - 1 else "j")
    sk.fill("body", "left", lambda i, j, w, h: "q" if i == w - 1 or j == h - 1 else "j")
    sk.fill("body", "top", lambda i, j, w, h: "c" if 2 <= i <= 5 and j >= 1 else "j")
    sk.fill("body", "bottom", lambda i, j, w, h: "q")

    # ---- 몸 바깥 레이어: 겉옷만 (V 자 안쪽은 비움 -> 겉옷이 속옷 위로 살짝 떠 보인다)
    sk.grid("jacket", "front", jacket_only(body_front))
    sk.grid("jacket", "back", BODY_BACK)
    sk.fill("jacket", "right", lambda i, j, w, h: "q" if i == 0 or j == h - 1 else "j")
    sk.fill("jacket", "left", lambda i, j, w, h: "q" if i == w - 1 or j == h - 1 else "j")
    sk.fill("jacket", "top", lambda i, j, w, h: "." if 2 <= i <= 5 else "J")
    sk.fill("jacket", "bottom", lambda i, j, w, h: ".")

    # ---- 팔 (오른팔을 그리고 왼팔은 좌우 반전)
    sk.grid("right_arm", "front", ARM_FRONT)
    sk.grid("right_arm", "right", ARM_OUTER)
    sk.grid("right_arm", "left", ARM_INNER)
    sk.grid("right_arm", "back", ARM_BACK)
    sk.fill("right_arm", "top", lambda i, j, w, h: "J" if j >= 2 else "j")
    sk.fill("right_arm", "bottom", lambda i, j, w, h: "d")
    sk.mirror("right_arm", "left_arm")

    # 소매 바깥 레이어: 0~8행만 (소맷부리와 손은 비움)
    for face, rows in (("front", ARM_FRONT), ("right", ARM_OUTER), ("left", ARM_INNER), ("back", ARM_BACK)):
        sk.grid("right_sleeve", face, [r if n <= 8 else ". . . ." for n, r in enumerate(rows)])
    sk.fill("right_sleeve", "top", lambda i, j, w, h: "J" if j >= 2 else "j")
    sk.fill("right_sleeve", "bottom", lambda i, j, w, h: ".")
    sk.mirror("right_sleeve", "left_sleeve")

    # ---- 다리 (바깥 레이어는 비워 둔다)
    sk.grid("right_leg", "front", LEG_FRONT)
    sk.grid("right_leg", "right", LEG_SIDE)
    sk.grid("right_leg", "left", flip(LEG_SIDE))
    sk.grid("right_leg", "back", LEG_BACK)
    sk.fill("right_leg", "top", lambda i, j, w, h: "p")
    sk.fill("right_leg", "bottom", lambda i, j, w, h: "o")
    sk.mirror("right_leg", "left_leg")

    return sk


def project_part(base, part):
    """몸통 부품의 여섯 면을 머리 UV 로 옮긴 스킨 사본을 만든다."""
    sk = Skin(base.palette)
    sk.img = base.img.copy()
    sk.img.paste((0, 0, 0, 0), (32, 0, 64, 16))  # 부품 스킨에서는 모자(바깥 머리) 레이어를 지운다
    source = {"body": "body", "arm": "right_arm", "leg": "right_leg"}[part]
    for face in ("top", "bottom"):
        sx, sy, w, h = face_rect(source, face)
        patch = sk.img.crop((sx, sy, sx + w, sy + h)).resize((8, 8), Image.NEAREST)
        dx, dy, _, _ = face_rect("head", face)
        sk.img.paste(patch, (dx, dy))
    sk.grid("head", "front", MODEL_FRONTS[part])
    side = MODEL_VERTICALS[part]["side"]
    sk.grid("head", "right", side)
    sk.grid("head", "left", flip(side))
    sk.grid("head", "back", MODEL_VERTICALS[part]["back"])
    return sk


def main():
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parent
    out.mkdir(parents=True, exist_ok=True)
    build("principal").img.save(out / "principal.png")
    print(out / "principal.png")
    vice = build("vice_principal")
    vice.img.save(out / "vice_principal.png")
    print(out / "vice_principal.png")
    for part in MODEL_FRONTS:
        path = out / f"vice_{part}.png"
        project_part(vice, part).img.save(path)
        print(path)


if __name__ == "__main__":
    main()
