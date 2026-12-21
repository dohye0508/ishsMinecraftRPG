# 🗡️ ISHS RPG 커스텀 아이템 가이드

커스텀 아이템의 **이름, 재료, 설명, 효과**는 모두 [`configs/ishsMinecraftRpg/items.yml`](../configs/ishsMinecraftRpg/items.yml)에서 코드 수정 없이 편집합니다.
`/give` 명령어로는 지급할 수 없고, 전용 명령어 **`/아이템지급 [플레이어] [아이템ID]`** (OP 전용)로만 지급할 수 있습니다.

> 이 표는 기본 아이템의 효과 요약입니다. 실제 값(수치, 지속시간 등)은 `items.yml`이 항상 최신입니다.

## 📋 아이템 목록

| 아이템ID | 이름 | 효과 |
| :--- | :--- | :--- |
| `demerit_card` | 왕사감의 벌점카드 | 공격 적중 시 대상에게 약화(Weakness II) 5초 부여, 6초 쿨타임 |
| `wanil_staff` | 완일쌤의 지팡이 | 특수 효과 없는 평범한 무기 (이름/설명만 커스텀) |
| `jasmine_flower` | 자스민 꽃 | 우클릭 시 체력 6 회복, 소모품 |
| `schema` | 스키마 | 우클릭 시 90초간 공격력(힘 II)+이동속도(신속 II) 증가, 소모품 |
| `changbong_spear` | 이창봉도 창이다 | 공격 적중 시 대상을 강하게 찔러 밀쳐냄 |
| `changbong_rod` | 이창봉도 봉이다 | 공격 적중 시 대상을 후려쳐 하늘로 띄움 |
| `comfort_blanket` | 애착담요 | 우클릭 시 30초간 이동속도 소폭 증가(속도 I), 재사용 대기 60초, 소모되지 않음 |
| `jeonhaeseong` | 전해성 (剪海星) | 우클릭 시 60초간 수중 호흡 + 돌고래의 은총, 재사용 대기 90초 |
| `cyburger` | 싸이버거 | 우클릭 시 체력 8 회복 + 10초간 재생, 소모품 |
| `kyungsoo_soul` | 경수킴님의 영혼 | 우클릭 시 20초간 흡수 체력 II + 저항, 재사용 대기 120초 |
| `dirty_labcoat` | 꼬질꼬질한 실험복 | 효과 없는 장식 아이템 (영교쌤 퀘스트 보상용) |

## 🏫 곰솔제 학교 특수 자원

곰솔제 거점전의 중간 단계 재료입니다. 야생에서는 나오지 않고 학교 NPC 의뢰로만 받으며, 동아리 특수 아이템과 전설 조각의 재료가 됩니다.
받는 곳과 재료, 팀별 제한은 [`festival-quests.yml`](../configs/ishsMinecraftRpg/festival-quests.yml)에 있고, 표 전체와 경기 속도 목표는 [기획팀_가이드.md](기획팀_가이드.md)의 "학교 특수 자원과 경기 속도"에 있습니다.

| 아이템ID | 이름 | 재질 | 받는 곳 | 쓰는 곳 |
| :--- | :--- | :--- | :--- | :--- |
| `school_ramen` | 교실 라면 | 그릇 | 야자실 라면 선배 | LOGIC 로지노 칩, 전설 조각 |
| `pond_sample` | 연못 물 표본 | 바다의 심장 | 생태연못 지킴이 | QUASAR 양동이, TNT 녹물포션, LOTTOL 마이크로피펫, 전설 조각 |
| `lab_report` | 실험 보고서 | 종이 | 화학실 조교 | WIN 블랙홀, QUASAR 관측 렌즈, TNT 두 아이템, PLUTONIUM 94번 원소, 전설 조각 |
| `office_stamp` | 교무실 결재 도장 | 벽돌 | 교감선생님 | TNT 시한 화약, PLUTONIUM 두 아이템, LOTTOL 전국특상, 전설 조각 |
| `library_page` | 도서관 낡은 책장 | 책 | 지혜의 샘 사서 | PLUTONIUM 자율주행 자동차, LOGIC 파이, 전설 조각 |
| `cat_pawprint` | 인곽냥이 발도장 | 토끼발 | 인천과학고양이 | WIN 깡통, 전설 조각 |
| `school_milk` | 급식 우유 | 점토 | 급식실 조리사님 | LOGIC 파이, 전설 조각 |

특수 자원의 재질은 우클릭으로 먹거나 설치하거나 물을 채울 수 없는 것만 씁니다. (그런 재질이면 아이템이 바뀌거나 사라집니다) 새 특수 자원을 추가할 때도 같은 기준으로 고르고, `festival-quests.yml`의 `special-resources`에 ID를 넣습니다.

## 🚀 지급 방법

* **인게임 직접 지급**: `/아이템지급 [닉네임] [아이템ID]`
  예) `/아이템지급 도혜 jasmine_flower`
* **BetonQuest 퀘스트 보상으로 지급**: `main.yml`의 `events:` 섹션에 아래처럼 `command` 이벤트로 등록하면
  다른 보상들과 동일하게 퀘스트 완료 시 자동 지급됩니다.
  ```yaml
  events:
    give_jasmine: "command 아이템지급 %player% jasmine_flower"
  ```
  이렇게 만든 이벤트를 기존 보상 `folder` 이벤트(`logic_quest_reward` 등)에 추가해서 연결하면 됩니다.

## 🔧 새 아이템 추가 / 효과 수정

`items.yml`에 새 아이템 ID(영어 소문자)를 추가하고, 기능은 `effects`에 정의합니다. 코드 수정은 필요 없습니다.

```yaml
items:
  speed_candy:
    material: SUGAR
    name: "&e스피드 사탕"
    lore:
      - "&7먹으면 잠깐 빨라진다."
    effects:
      - trigger: RIGHT_CLICK        # 우클릭 시 발동
        consume: true               # 사용하면 1개 소모
        cooldown: 3                 # 재사용 대기시간 3초
        message: "&e🍬 몸이 가벼워졌다!"
        sound: ENTITY_PLAYER_BURP
        actions:
          - type: POTION
            potion: SPEED
            seconds: 30
            level: 2
```

### 효과 구성

| 항목 | 설명 |
| :--- | :--- |
| `trigger` | `RIGHT_CLICK`(우클릭) / `HIT`(들고 공격 적중) |
| `cooldown`, `consume` | 재사용 대기시간(초), 사용 시 1개 소모(`RIGHT_CLICK` 전용) |
| `message`, `target-message` | 사용자 / 맞은 대상(`HIT` 전용)에게 보낼 메시지 |
| `sound`, `particle` | 효과음, 파티클 (대문자 이름. 상세 옵션은 `items.yml` 상단 주석 참고) |
| `actions` | 실제 동작 목록 |

### 동작 종류 (`actions`)

| type | 설명 | 주요 값 |
| :--- | :--- | :--- |
| `HEAL` | 사용자 체력 회복 | `amount` (2 = 하트 1칸) |
| `POTION` | 포션 효과 부여 | `potion`, `seconds`, `level`, `target`(`SELF`/`TARGET`) |
| `KNOCKBACK` | 맞은 대상을 밀쳐냄 (`HIT` 전용) | `strength`, `lift` |
| `LAUNCH` | 맞은 대상을 위로 띄움 (`HIT` 전용) | `height` |

한 아이템에 `effects`를 여러 개, 한 효과에 `actions`를 여러 개 넣을 수 있습니다. (예: `schema`는 힘과 신속을 한 번에 부여)

위 4가지 동작으로 표현할 수 없는 새로운 종류의 효과(예: 소환, 순간이동)는 코드 추가가 필요합니다.
동작 실행은 [`CustomItemListener.java`](../src/main/java/kr/ishs/raibit/ishsMinecraftRpg/item/CustomItemListener.java), YAML 해석은 [`ItemEffect.java`](../src/main/java/kr/ishs/raibit/ishsMinecraftRpg/item/ItemEffect.java)에 있습니다.
