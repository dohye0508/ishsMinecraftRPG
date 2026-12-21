# NPC 스킨

직접 그린 NPC 스킨(64×64, 클래식 4px 팔)과 이를 만드는 스크립트입니다. Python 3와 Pillow가 필요합니다.

| 파일 | 설명 |
| :--- | :--- |
| `principal.png` | 교장선생님 스킨 |
| `vice_principal.png` | 교감선생님 스킨 |
| `generate_skins.py` | 두 스킨을 픽셀 단위로 그리는 스크립트. 글자 격자(한 글자 = 한 픽셀)로 적혀 있습니다 |
| `render_preview.py` | 스킨을 사람 모양으로 조립해 미리보기 PNG를 만듭니다 |
| `mineskin_upload.py` | 스킨 PNG를 MineSkin에 올려 `npcs.yml`에 붙여 넣을 `skin-texture`, `skin-signature`를 출력합니다 |

```text
python -I tools/npc-skins/generate_skins.py                       # PNG 다시 만들기
python -I tools/npc-skins/render_preview.py 미리보기.png tools/npc-skins/principal.png tools/npc-skins/vice_principal.png
python -I tools/npc-skins/mineskin_upload.py tools/npc-skins/principal.png
```

스킨을 고쳤다면 MineSkin에 다시 올리고 `configs/ishsMinecraftRpg/npcs.yml`의 두 값을 바꿔야 게임에 반영됩니다.
실제 인물을 참고할 때 사진은 저장소나 외부 사이트에 올리지 않습니다. 만든 스킨 PNG만 올립니다.
