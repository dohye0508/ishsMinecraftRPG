"""학교 NPC 스킨과 오프라인 미리보기를 만든다."""
import argparse
import base64
import csv
import json
import sys
import zipfile
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT.parent))
from generate_skins import FACES, PARTS, face_rect
from art import additions, council, extra, plu, quasar, teachers, tnt, uniform, win

VIEWER = ROOT / "viewer"
BUILD = ROOT / "build"


def designs():
    return {
        "lee_junwoo": additions.junwoo().img,
        "park_chaewon": additions.chaewon().img,
        "hyeonjun": additions.teacher().img,
        "kim_seungchan": extra.student().img,
        "park_yeonggyo": extra.teacher().img,
        "kim_gyeongmin": teachers.make(False),
        "kim_ilgyu": teachers.make(True),
        "park_serin": tnt.build(False),
        "won_dagyeong": tnt.build(True),
        "baek_jihun": quasar.make(False),
        "jeong_doyun": quasar.make(True),
        "bae_yun": council.make(False),
        "kim_gyuwon": council.make(True),
        **dict(plu.designs()),
        **{key: win.make(i) for i, key in enumerate(win.NAMES)},
    }


def validate(im, path):
    if im.mode != "RGBA" or im.size != (64, 64):
        raise ValueError(f"{path} 스킨 규격이 맞지 않습니다.")
    alpha = im.getchannel("A")
    for part in PARTS:
        for face in FACES:
            x, y, w, h = face_rect(part, face)
            rect = x, y, x + w, y + h
            if part in ("head", "body", "right_arm", "left_arm", "right_leg", "left_leg"):
                if alpha.crop(rect).getextrema() != (255, 255):
                    raise ValueError(f"{path} {part}.{face}에 투명한 픽셀이 있습니다.")
            alpha.paste(0, rect)
    if alpha.getbbox():
        raise ValueError(f"{path} 전개도 밖에 픽셀이 있습니다.")


def encode(data):
    return base64.b64encode(data).decode("ascii")


def texture(im, path):
    validate(im, path)
    path.parent.mkdir(parents=True, exist_ok=True)
    im.save(path)
    # 미리보기의 픽셀 색인과 다운로드용 PNG를 한 파일에 넣는다.
    colors = {}
    indices = bytes(colors.setdefault(px, len(colors)) for px in im.get_flattened_data())
    palette = bytes(ch for rgba in colors for ch in rgba)
    return dict(idx=encode(indices), palette=encode(palette), png=encode(path.read_bytes()))


def generate(sheets):
    with (ROOT / "roster.tsv").open(encoding="utf-8") as f:
        people = list(csv.DictReader(f, delimiter="\t"))
    originals = designs()
    if sorted(originals) != sorted(p["id"] for p in people):
        raise ValueError("스킨 ID와 명단이 다릅니다.")

    BUILD.mkdir(exist_ok=True)
    files = []
    for person in people:
        key, choice = person["id"], person["choice"]
        ref = originals[key]
        options = ("teacher",) if choice == "teacher" else ("trousers", "skirt")
        if choice not in options:
            raise ValueError(f"{key} 기본 복장을 확인하세요.")
        person["outfits"] = {}
        for kind in options:
            im = ref if kind == "teacher" else uniform.build(key, ref, kind == "skirt")
            folder = ROOT / "skins" if kind == choice else ROOT / "alternatives" / kind
            path = folder / (key + ".png")
            person["outfits"][kind] = texture(im, path)
            files.append(path)

    html = (VIEWER / "gallery.template").read_text(encoding="utf-8")
    for name in ("controls", "model"):
        html = html.replace(f"/* {name.upper()} */", (VIEWER / (name + ".js")).read_text(encoding="utf-8"))
    data = json.dumps(people, ensure_ascii=False, separators=(",", ":")).replace("<", "\\u003c")
    (BUILD / "index.html").write_text(html.replace("/* DATA */", data), encoding="utf-8")
    with zipfile.ZipFile(BUILD / "ISHS-uniforms.zip", "w", zipfile.ZIP_DEFLATED) as archive:
        for path in files + [ROOT / "roster.tsv"]:
            archive.write(path, path.relative_to(ROOT))
        archive.write(BUILD / "index.html", "index.html")
        if sheets:
            from viewer.sheets import render
            for path in render(people, ROOT, BUILD):
                archive.write(path, path.name)
    print(f"NPC {len(people)}명, 스킨 {len(files)}개를 만들었습니다.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sheets", action="store_true", help="앞뒤 모습 비교표를 ZIP에 추가합니다.")
    generate(parser.parse_args().sheets)
