"""갤러리와 같은 렌더러로 앞뒤 모습 비교표를 만든다."""
import base64
import json
import os
from pathlib import Path
from subprocess import check_output

from PIL import Image, ImageDraw, ImageFont

INK = "#122d38"
TINTS = ["#c04538", "#246d95", "#bb3659", "#6655a9", "#207a69", "#95591f", "#47714a"]
TONES = ["#f9e3d8", "#dcebf5", "#f9dfe6", "#e7e2fa", "#d6f2ec", "#f7ebce", "#e3eee1"]
TAGS = dict(TNT=0, PLUTONIUM=1, WIN=2, QUASAR=3, LOGIC=4, 학생회장=5, 학생=5)


def font(size):
    if "NPC_FONT" in os.environ:
        return ImageFont.truetype(os.environ["NPC_FONT"], size)
    return ImageFont.truetype("/System/Library/Fonts/AppleSDGothicNeo.ttc", size, index=6)


def render(people, root, build):
    model = Path(__file__).with_name("model.js").read_text(encoding="utf-8")
    code = model + """
const skins = JSON.parse(require('fs').readFileSync(0, 'utf-8'));
for (const [i, raw] of skins.entries()) {
  const angle = process.argv[1] === 'back' ? 158 : [22, 0, -22][i % 3];
  process.stdout.write(Buffer.from(model(Buffer.from(raw, 'base64'), 360, 500, angle, 8, 0)));
}
"""
    skins = []
    for person in people:
        with Image.open(root / "skins" / (person["id"] + ".png")) as im:
            skins.append(base64.b64encode(im.tobytes()).decode("ascii"))

    w, h = 360, 500
    size = w * h * 4
    for side, label in [("front", "앞모습"), ("back", "뒷모습")]:
        page = Image.new("RGB", (2404, 215 + 615 * ((len(people) + 5) // 6)), "#f9faf8")
        g = ImageDraw.Draw(page)
        g.text((60, 48), "곰솔제 NPC 교복", font=font(68), fill=INK)
        g.text((2342, 83), f"{label}    /    {len(people)}명", font=font(34), fill=INK, anchor="rm")
        g.line((60, 151, 2344, 151), fill="#c6d3d6", width=3)
        pixels = check_output(["node", "-e", code, side], input=json.dumps(skins).encode())
        for i, person in enumerate(people):
            x, y = 60 + i % 6 * 384, 190 + i // 6 * 615
            t = TAGS.get(person["role"], 6)
            g.rounded_rectangle((x, y, x + w, y + h), radius=20, fill=TONES[t])
            shadow = tuple(int(TONES[t][j:j+2], 16) * 89 // 100 for j in (1, 3, 5))
            g.ellipse((x + 75, y + 437, x + 285, y + 474), fill=shadow)
            skin = Image.frombytes("RGBA", (w, h), pixels[i * size:(i + 1) * size])
            page.paste(skin, (x, y), skin)
            g.text((x + w/2, y + h + 42), person["name"], font=font(38), fill=INK, anchor="mm")
            g.text((x + w/2, y + h + 82), person["role"], font=font(24), fill=TINTS[t], anchor="mm")
        path = build / (side + ".png")
        page.save(path)
        yield path
