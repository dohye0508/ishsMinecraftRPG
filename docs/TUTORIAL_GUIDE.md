# 🎓 ISHS RPG 입장 흐름 가이드

서버 접속부터 동아리 선택, 첫 NPC 대화까지의 흐름과 각 단계의 수정 위치를 정리한 문서입니다.

---

## 첫 경기 안내

인증한 참가자에게 채팅으로 다음 행동을 안내합니다. `/튜토리얼`은 지금 가진 재료와 아이템에 맞는 안내를 다시 보여 줍니다. `/튜토리얼 건너뛰기`로 끄고 `/튜토리얼 다시`로 켭니다.

1. 이동의 별로 백운산에 가서 동아리 의뢰 재료를 모으세요. `/퀘스트`에서 다른 의뢰를 골라도 됩니다.
2. 재료를 다 모으면 담당 NPC와 보상이 표시됩니다. `/학교`로 돌아가 교환하세요. 조합 의뢰는 조합대를 쓰세요.
3. 동아리 특수 아이템이나 전설 아이템을 들고 적 신호기를 우클릭하세요. 적 거점 체력이 줄어들면 안내가 끝납니다.

완료하거나 건너뛴 기록은 플레이어별로 저장합니다. 진행 중에 재접속하거나 새 경기를 시작하면 가방에 맞춰 안내를 이어 갑니다.

## 🔄 입장 흐름

```text
[서버 접속]
   └─► [리로스쿨 인증 (ID/PW 채팅 입력)]            config.yml 의 auth
         └─► [인증 성공]
               └─► [동아리 선택 GUI 팝업]              clubs.yml
                     └─► 동아리 스탯 보너스 적용
                           └─► [최초 스폰]            config.yml 의 spawn.first
                                 └─► 교감선생님 NPC 대화  npcs.yml, conversations/vice_principal.yml
```

| 단계 | 수정 위치 |
|---|---|
| 인증 사용 여부, 인증 대기소 위치, 테스트 계정 | `ishsMinecraftRpg/config.yml` (`auth`) |
| 동아리 이름, 아이콘, 가입 보너스 | `ishsMinecraftRpg/clubs.yml` |
| 최초 스폰 위치, 맵 경계 | `ishsMinecraftRpg/config.yml` (`spawn`, `border`) |
| NPC 위치·이름·스킨 | `ishsMinecraftRpg/npcs.yml` 또는 게임의 `/엔피씨` 명령 |
| NPC 대사 | `BetonQuest/QuestPackages/default/conversations/*.yml` |

---

## 1. 교감선생님 NPC

현재 NPC는 교장선생님과 교감선생님입니다. ([NPC_LIST.md](NPC_LIST.md))
교감선생님은 `conversation: vice_principal`로 연결되어 있고 대사는 `conversations/vice_principal.yml`에 있습니다.

```yaml
conversations:
  vice_principal:
    quester: "교감선생님"
    first: start
    NPC_options:
      start:
        text: "&e[교감선생님]&f 인천과학고등학교 입학을 환영한다네, 신입생! ..."
        pointers: end_ok
```

대사를 고친 뒤 `/bq reload`로 적용합니다. 튜토리얼 보상(목검 지급 등)이나 퀘스트 시작을 이 대화에 연결하려면 `events:`에 `main.yml`의 이벤트 이름을 적습니다. (예시는 [기획팀 가이드](기획팀_가이드.md)의 "퀘스트와 NPC 추가")

---

## 2. 적용

1. `configs/배포.bat`을 실행합니다.
2. 게임에서 OP가 `/설정리로드`, `/bq reload`를 입력합니다.
3. 접속부터 NPC 대화까지 한 번 직접 진행해 확인합니다.
