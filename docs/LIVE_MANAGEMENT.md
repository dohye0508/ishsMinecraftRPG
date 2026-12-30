# 서버를 켠 채로 관리하기

경기 중에도 설정과 명령어를 바꿀 수 있습니다. 바꿔도 경기 시간, 점수, 플레이어가 놓은 블록은 그대로입니다.

| 바꿀 것 | 방법 | 서버 재시작 |
|---|---|---|
| 설정 값 하나 | 게임이나 콘솔에서 `/설정 변경 plans.yml guide.enabled true` | 필요 없음 |
| 설정 파일, 대화, 퀘스트, 몬스터 | 관리 화면 | 필요 없음 |
| 새 명령어 | `live-commands.yml` | 필요 없음 |
| 최대 인원, 시야 거리, 소개 글, 화이트리스트 등 | 관리 화면의 서버 설정 | 필요 없음 |
| 플러그인 코드 (메서드 안의 내용) | [tools/live-patch](../tools/live-patch/README.md) | 필요 없음 |
| 새 클래스·메서드, 플러그인 추가, Geyser·Floodgate 설정, 베드락 아이템 그림 | 서버 폴더에 넣고 재시작 | 필요 |

## /설정

OP만 쓸 수 있습니다. 파일 이름과 항목은 Tab으로 완성됩니다.

- `/설정 목록` 고칠 수 있는 파일
- `/설정 보기 gameplay.yml world` 항목 보기
- `/설정 변경 messages.yml level-up.hint &7새 문구` 바꾸고 바로 적용. 주석과 줄바꿈은 그대로 남습니다.
- `/설정 되돌리기 messages.yml` 마지막으로 바꾸기 전으로. 한 번 더 치면 다시 바꾼 내용으로 돌아갑니다.

바꾸기 전 파일은 `plugins/ishsMinecraftRpg/state/config-backups`에 300개까지 남습니다. 형식이 틀리면 저장하지 않고, 저장했는데 게임이 받아들이지 않으면 파일을 되돌립니다. `/설정리로드`도 읽을 수 없는 파일이 있으면 아무것도 바꾸지 않습니다.

서버에서 바꾼 내용은 저장소에 저절로 올라가지 않습니다. `configs/서버에서_가져오기.bat`으로 가져온 뒤 커밋하세요.

## 명령어 만들기

`live-commands.yml`에 적고 `/설정리로드`를 하면 바로 생깁니다. 쓰는 법은 파일 맨 위에 있습니다.

```yaml
commands:
  공지:
    description: "모두에게 공지"
    run:
      - "broadcast: &6[공지] &f{args}"
```

`console:` 줄은 관리자 권한으로 실행됩니다. 플레이어가 적은 값에는 한글, 영문, 숫자와 `_ . : ~ + -`만 넣을 수 있어서 `@a` 같은 대상은 들어가지 않습니다.

## 관리 화면

1. `config.yml`의 `manage.enabled`를 `true`로 바꾸고 `/설정리로드`를 합니다.
2. 서버 컴퓨터에서 `http://127.0.0.1:8170`을 엽니다.
3. `plugins/ishsMinecraftRpg/state/manage-token.txt`에 있는 비밀번호를 넣습니다.

다른 기기에서 열려면 서버의 Tailscale 주소를 `manage.bind`에 더하고, 방화벽에서 이 포트를 Tailscale 주소(`100.64.0.0/10`)에만 엽니다.

**비밀번호를 아는 사람은 콘솔 명령어를 모두 쓸 수 있습니다.** 공유기에서 이 포트를 열지 마세요. 플러그인은 인터넷에 드러나는 주소와 `0.0.0.0`에서는 포트를 열지 않고, 비밀번호를 1분에 10번 틀린 주소는 1분 동안 막습니다. 누가 무엇을 바꿨는지는 서버 로그에 `[관리]`로 남습니다.

### 서버 설정

마인크래프트에 들어 있는 관리 프로토콜을 씁니다. `server.properties`에 아래처럼 적고 서버를 한 번만 껐다 켭니다.

```properties
management-server-enabled=true
management-server-host=127.0.0.1
management-server-port=25585
management-server-tls-enabled=false
```

`management-server-secret`은 서버가 만들어 둔 값을 그대로 둡니다. 이 포트는 서버 컴퓨터 안에서만 쓰므로 방화벽에서 열지 않습니다.

### 프로그램에서 쓰기

`Authorization: Bearer <비밀번호>`를 붙여 부릅니다. `GET`은 `status`, `files`, `log`, `server`, 나머지는 JSON을 보내는 `POST`입니다.

```bash
curl -H "Authorization: Bearer $TOKEN" http://127.0.0.1:8170/api/status
curl -H "Authorization: Bearer $TOKEN" -d '{"command":"list"}' http://127.0.0.1:8170/api/command
curl -H "Authorization: Bearer $TOKEN" -d '{"file":"plans.yml","key":"guide.enabled","value":false}' http://127.0.0.1:8170/api/value
```

| 주소 | 보내는 값 | 하는 일 |
|---|---|---|
| `/api/read` | `file` | 파일 읽기. `version`을 함께 돌려줍니다 |
| `/api/write` | `file`, `text`, `version` | 저장하고 적용. 그 사이 파일이 바뀌었으면 거절합니다 |
| `/api/value` | `file`, `key`, `value` | 값 하나 바꾸기. `value`를 빼면 읽기 |
| `/api/undo` | `file` | 되돌리기 |
| `/api/reload` | `{}` | `/설정리로드` |
| `/api/command` | `command` | 콘솔 명령어 |
| `/api/server` | `name`, `value` | 서버 설정 |
