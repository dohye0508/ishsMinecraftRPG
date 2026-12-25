# 학교 지도 그림 만들기

`/지도`로 켜는 지도의 그림(`configs/ishsMinecraftRpg/plans/*.png`)을 월드에서 뽑아 그립니다. 건물 안의 벽이나 문, 이름표를 고쳤으면 다시 그려야 지도와 맞습니다.

## 준비

Windows(굴림 글꼴을 씁니다)와 Python 3, 그리고 아래 패키지가 필요합니다.

```
pip install numpy pillow scipy pyyaml
```

## 그리기

1. 서버 콘솔에서 `save-all flush`를 입력해 월드를 저장합니다. 서버를 끌 필요는 없습니다.
2. 프로젝트 폴더에서 실행합니다. 3초쯤 걸립니다.

```
python tools/floor-plans/make_plans.py <서버 폴더>/world/dimensions/minecraft/overworld/region configs/ishsMinecraftRpg/plans
```

3. `configs/ishsMinecraftRpg/plans` 폴더의 그림을 서버의 `plugins/ishsMinecraftRpg/plans`에 넣고 게임에서 `/설정리로드`를 입력합니다. 화면에 고정된 지도는 리소스팩이 바뀌므로 접속 중인 사람에게 다시 받겠냐고 묻습니다.
4. 서버가 만든 `plugins/ishsMinecraftRpg/school-map.zip`을 `plans.yml`의 `screen.url`이 가리키는 GitHub 릴리스에 다시 올리고, 게임에서 `/설정리로드`를 한 번 더 입력합니다.

```
gh release upload school-map <서버 폴더>/plugins/ishsMinecraftRpg/school-map.zip --clobber
```

`!`로 시작하는 줄이 나오면 그 방의 이름은 지도에 적히지 않은 것입니다.

## 고칠 곳

방 이름은 문 옆의 이름표에서 자동으로 읽습니다. 나머지는 `make_plans.py` 위쪽의 표에 있습니다.

| 표 | 내용 |
|---|---|
| `FLOORS` | 층마다 바닥 블록의 Y, 건물 둘레, 계단과 승강기, 이름표가 없는 방 |
| `FLOORS`의 `turn=True` | 그림을 180도 돌려 남쪽을 위로 둡니다. `plans.yml`에도 `turned: true`를 적습니다 |
| `NAMES` | 이름표의 글을 지도에 어떻게 적을지. 빈칸에서 줄을 바꾸고, 비워 두면 이름을 적지 않습니다 |
| `BRIDGES`, `PLACES` | 실외 지도의 다리와 글자 |

건물을 옮기거나 층을 더했으면 `plans.yml`의 `corner`와 `y`도 고칩니다. `corner` 값은 도구를 실행하면 화면에 나옵니다. 실외 지도의 건물 둘레는 `zones.yml`을 따릅니다.
