"""스킨 PNG 를 MineSkin 에 올려 Mojang 서명을 받고, npcs.yml 에 붙여 넣을 두 줄을 출력한다.

실행: python -I tools/npc-skins/mineskin_upload.py <스킨.png> [스킨2.png ...]
API 키(https://account.mineskin.org/keys, 무료)를 환경 변수 MINESKIN_API_KEY 에 넣으면 그 키로 올린다.
키가 없어도 올릴 수 있지만 1분에 몇 번으로 제한된다.

출력 예)
  # principal.png
      skin-texture: "ewogICJ0aW1lc3..."
      skin-signature: "Yx3f..."

- 스킨 PNG 파일만 보낸다. 이름 등 다른 정보는 보내지 않는다.
- 클래식(4px 팔) 스킨으로, 목록에 공개되지 않게(unlisted) 올린다.
"""

import json
import os
import sys
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path

API = "https://api.mineskin.org"
USER_AGENT = "npc-skin-uploader/1.0"


def request(method, path, key, body=None, content_type=None):
    req = urllib.request.Request(API + path, data=body, method=method)
    req.add_header("User-Agent", USER_AGENT)
    req.add_header("Accept", "application/json")
    if key:
        req.add_header("Authorization", "Bearer " + key)
    if content_type:
        req.add_header("Content-Type", content_type)
    try:
        with urllib.request.urlopen(req, timeout=60) as res:
            return res.status, json.loads(res.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        text = e.read().decode("utf-8", "replace")
        try:
            return e.code, json.loads(text)
        except ValueError:
            return e.code, {"raw": text}


def multipart(png):
    boundary = uuid.uuid4().hex
    parts = []
    for name, value in (("variant", "classic"), ("visibility", "unlisted")):
        parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"\r\n\r\n{value}\r\n'.encode())
    parts.append(
        f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="skin.png"\r\n'
        f"Content-Type: image/png\r\n\r\n".encode() + png + b"\r\n")
    parts.append(f"--{boundary}--\r\n".encode())
    return b"".join(parts), "multipart/form-data; boundary=" + boundary


def upload(path, key):
    body, ctype = multipart(Path(path).read_bytes())
    status, data = request("POST", "/v2/queue", key, body, ctype)
    if status not in (200, 202):
        raise SystemExit(f"{path}: 올리기 실패 ({status}) {json.dumps(data, ensure_ascii=False)[:500]}")
    job = data["job"]["id"]
    for _ in range(60):
        if data.get("skin"):
            return data["skin"]
        if data.get("job", {}).get("status") == "completed" and data["job"].get("result"):
            status, info = request("GET", "/v2/skins/" + data["job"]["result"], key)
            if status == 200 and info.get("skin"):
                return info["skin"]
        if data.get("job", {}).get("status") == "failed":
            raise SystemExit(f"{path}: MineSkin 처리 실패 {json.dumps(data, ensure_ascii=False)[:500]}")
        time.sleep(2)
        status, data = request("GET", f"/v2/queue/{job}", key)
        if status not in (200, 202):
            raise SystemExit(f"{path}: 상태 확인 실패 ({status}) {json.dumps(data, ensure_ascii=False)[:500]}")
    raise SystemExit(f"{path}: 시간 초과")


def main():
    key = os.environ.get("MINESKIN_API_KEY", "").strip()
    if not key:
        print("# MINESKIN_API_KEY 가 없어 키 없이 올립니다. (횟수 제한이 있습니다)", file=sys.stderr)
    for path in sys.argv[1:]:
        skin = upload(path, key)
        data = skin["texture"]["data"]
        print(f"# {Path(path).name}  (MineSkin {skin.get('uuid', '')})")
        print(f'    skin-texture: "{data["value"]}"')
        print(f'    skin-signature: "{data["signature"]}"')


if __name__ == "__main__":
    main()
