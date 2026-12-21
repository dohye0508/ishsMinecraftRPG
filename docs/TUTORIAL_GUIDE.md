# 🎓 ISHS RPG 입장 흐름 가이드

서버 접속부터 동아리 선택, 첫 NPC 대화까지의 흐름과 각 단계의 수정 위치를 정리한 문서입니다.

---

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

## 1. 스킬 사용법

스킬은 **동아리마다 다릅니다.** 동아리에 가입하면 핫바 5~9번 칸(숫자키 5~9)에 그 동아리의 **스킬 아이템**이 자동으로 생기고, 레벨이 오르면 새 스킬이 더 생깁니다.

- 스킬 아이템을 들고 **우클릭**하면 마나를 써서 발동합니다. 스킬마다 쿨타임이 따로 있습니다.
- 한 칸에 스킬이 여러 개면 **Shift+우클릭**으로 다음 스킬로 바꿉니다.
- 사이드바(오른쪽 정보창)에 손에 든 스킬의 남은 쿨타임이 보입니다.
- 스킬 아이템은 버리거나 옮길 수 없고, 죽어도 떨어지지 않습니다. 1~4번 칸은 무기와 음식용으로 비어 있습니다.
- 같은 동아리원에게는 공격 스킬이 통하지 않고, 안전 구역(스폰 주변 등)에서는 스킬을 쓸 수 없습니다.

- 패시브 스킬은 해금 레벨부터 항상 켜져 있습니다. (아이템 없음)
- 단일 대상 스킬은 **조준선**에 걸린 플레이어에게 쓰입니다. 대상이 없으면 마나와 쿨타임을 쓰지 않는 스킬이 많습니다.
- 스킬은 플레이어에게만 통하고 몹에게는 효과가 없습니다.

| 동아리 | 대표 스킬 (숫자키 6 / 7 / 8, Lv 1 / 10 / 25) |
| :--- | :--- |
| LOGIC (수학) | LOGINO 룰렛 / 진형 파괴 / 귀류법 |
| WIN (물리) | 충격파 / 캔위성 발사 / 운동량 보존 |
| TNT (화학) | 화염구 / 연막탄 / 연쇄 반응 |
| LOTTOL (생명) | 광합성 / 흡혈 / 세포 분열 |
| QUASAR (천문) | 별빛 저격 / 워프 / 유성우 |
| PLUTONIUM (공학) | 중갑 모드 / 포탑 설치 / 원자로 과부하 |
| RAIBIT (정보) ⭐ | 숫자키 5~9에 9개 (/tp, /kick, /freeze, 입력 해킹, 관전 모드, 원격 조종, 백도어, sudo op, 봇넷). 가장 강한 동아리 |

스킬별 마나·쿨타임·효과는 [SKILL_LIST.md](SKILL_LIST.md)에 있습니다. 스킬 이름·설명·수치는 `skills/<동아리>.yml`에서 바꿉니다. 자세한 방법은 [기획팀 가이드](기획팀_가이드.md)를 참고합니다.

---

## 2. 교감선생님 NPC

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

## 3. 적용

1. `configs/배포.bat`을 실행합니다.
2. 게임에서 OP가 `/설정리로드`, `/bq reload`를 입력합니다.
3. 접속부터 NPC 대화까지 한 번 직접 진행해 확인합니다.
