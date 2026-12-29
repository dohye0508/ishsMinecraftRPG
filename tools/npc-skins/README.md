# NPC 스킨

직접 그린 NPC 스킨(64×64, 클래식 4px 팔)과 이를 만드는 스크립트입니다. Python 3와 Pillow가 필요합니다.

| 파일 | 설명 |
| :--- | :--- |
| `principal.png` | 교장선생님 스킨 |
| `vice_principal.png` | 교감선생님 얼굴/머리 스킨 |
| `vice_body.png` | 교감선생님 전용 체형의 몸통 큐브용 스킨 |
| `vice_arm.png` | 교감선생님 전용 체형의 팔 큐브용 스킨 (좌우 대칭) |
| `vice_leg.png` | 교감선생님 전용 체형의 다리 큐브용 스킨 (좌우 대칭) |
| `generate_skins.py` | 스킨들을 픽셀 단위로 그리는 스크립트. 글자 격자(한 글자 = 한 픽셀)로 적혀 있습니다 |
| `render_preview.py` | 스킨을 사람 모양으로 조립해 미리보기 PNG를 만듭니다 |
| `mineskin_upload.py` | 스킨 PNG를 MineSkin에 올려 `npcs.yml`에 붙여 넣을 `skin-texture`, `skin-signature`를 출력합니다 |

```text
python -I tools/npc-skins/generate_skins.py                       # PNG 다시 만들기
python -I tools/npc-skins/render_preview.py 미리보기.png tools/npc-skins/principal.png tools/npc-skins/vice_principal.png
python -I tools/npc-skins/render_preview.py --pose=compact build/vice-model-preview.png tools/npc-skins/vice_principal.png
python -I tools/npc-skins/mineskin_upload.py tools/npc-skins/principal.png
```

`--pose=compact` 미리보기는 교감선생님 전용 체형을 실제 크기로 조립합니다. 크기는 `src/main/resources/vice-model.json`이 정하며 `[x, y, z, width, height, depth]` 순서입니다. 숫자는 플레이어 모델의 픽셀 단위(한 픽셀 = 기본 사람 키의 1/32)이고, `x`가 0이 아닌 팔·다리는 좌우로 복제합니다.

스킨을 고쳤다면 MineSkin에 다시 올려 서명을 갱신해야 게임에 반영됩니다.

- `vice_principal.png`를 고쳤다면 `configs/ishsMinecraftRpg/npcs.yml`의 `vice_principal` 항목 두 값(`skin-texture`, `skin-signature`)을 바꿉니다. 전용 체형의 머리가 이 값을 그대로 씁니다.
- `vice_body.png`, `vice_arm.png`, `vice_leg.png`를 고쳤다면 각각 MineSkin에 올리고, 받은 값을 `src/main/resources/vice-model.json`의 `textures.body`, `textures.arm`, `textures.leg`에 바꿔 넣습니다.
- `npcs.yml`만 바꿨다면 서버에 배포하고 `/설정리로드`를 입력합니다. `vice-model.json`을 바꿨다면 플러그인을 다시 빌드하고 새 jar로 서버를 재시작합니다.

실제 인물을 참고할 때 사진은 저장소나 외부 사이트에 올리지 않습니다. 만든 스킨 PNG만 올립니다.

학생과 선생님 18명의 [교복 스킨과 미리보기](school/README.md)는 별도로 관리합니다.
