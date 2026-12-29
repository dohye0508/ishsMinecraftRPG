# 곰솔제 NPC 스킨

[기본 스킨](skins)에는 학생 14명과 선생님 4명의 64×64 클래식 스킨이 있습니다. 학생마다 [다른 교복](alternatives)도 한 벌씩 있습니다. [명단](roster.tsv)의 마지막 열에서 기본 복장을 정합니다.

박영교 선생님은 별도 시안입니다. 나머지 파일의 이름은 서버 설정의 NPC ID와 같습니다. 이 폴더를 수정해도 서버의 스킨은 바뀌지 않습니다.

## 미리보기와 ZIP 만들기

Python 3.10 이상과 Pillow 12.1 이상이 필요합니다. 저장소 루트에서 실행합니다.

```sh
python3 -B tools/npc-skins/school/generate.py
```

이 명령은 기본 스킨과 다른 교복 PNG를 다시 그립니다. 이 폴더 아래에 `build/index.html`과 `build/ISHS-uniforms.zip`도 만듭니다. HTML을 열고 캐릭터를 선택하면 마우스로 돌려 보거나 교복을 바꿔 PNG로 저장할 수 있습니다.

앞뒤 모습 비교표도 ZIP에 넣으려면 Node.js를 준비하고 `--sheets` 옵션을 붙입니다. macOS에서는 Apple SD 산돌고딕 Neo를 씁니다. 다른 환경에서는 `NPC_FONT` 환경 변수에 한글 글꼴 파일 경로를 지정합니다.

캐릭터별 픽셀과 색상은 [art](art)에, 공통 교복은 [uniform.py](art/uniform.py)에 있습니다. [갤러리 스크린샷](gallery.png)에서 18명의 기본 복장을 확인할 수 있습니다.
