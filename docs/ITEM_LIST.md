# 🗡️ ISHS RPG 커스텀 아이템 가이드

커스텀 아이템의 **이름, 재료, 설명, 효과**는 모두 [`configs/ishsMinecraftRpg/items.yml`](../configs/ishsMinecraftRpg/items.yml)에서 코드 수정 없이 편집합니다.
`/give` 명령어로는 지급할 수 없고, 전용 명령어 **`/아이템지급 [플레이어] [아이템ID]`** (OP 전용)로만 지급할 수 있습니다.

> 이 표는 기본 아이템의 효과 요약입니다. 실제 값(수치, 지속시간 등)은 `items.yml`이 항상 최신입니다.

## 📋 아이템 목록

| 아이템ID | 이름 | 효과 |
| :--- | :--- | :--- |
| `unknown_reagent` | 미지의 시약 병 | 공격 적중 시 4초간 독 I + 실명, 8초 쿨타임 |
| `wanil_staff` | 완일쌤의 지팡이 | 목검과 같은 위력 |
| `dumbbell` | 체력단련실 2kg 아령 | 돌도끼와 같은 위력 |
| `demerit_card` | 왕사감의 벌점카드 | 공격 적중 시 5초간 약화 II, 6초 쿨타임 |
| `jasmine_flower` | 자스민 꽃 | 자스민 티의 재료. 우클릭하면 안내 문구만 나옴 |
| `jasmine_tea` | 자스민 티 | 우클릭 시 8초간 재생 II, 소모품 |
| `schema` | 스키마 | 우클릭 시 30초간 힘 I + 신속 I, 소모품 |
| `hard_rock` | 짱@돌 | 나무도끼와 같은 위력 |
| `polished_rock` | 가공된 짱@돌 | 돌도끼와 같은 위력 |
| `vending_coin` | 자판기 동전 | 식당 입구 자판기에 넣는 동전 |
| `vending_drink` | 자판기 음료수 | 우클릭 시 5초간 재생 I + 15초간 신속 I, 소모품 |
| `ai_glasses` | ChatGPT | 우클릭 시 60초간 힘 II, 소모품 |
| `festival_heart` | 헌권쌤의 공감 | 공격 적중 시 8초간 약화 I, 10초 쿨타임 (교장선생님에게 레드스톤 6 + 사과 1) |
| `comfort_blanket` | 애착담요 | 우클릭 시 30초간 이동속도 소폭 증가(속도 I), 재사용 대기 60초, 소모되지 않음 |
| `jeonhaeseong` | 전해성 (剪海星) | 우클릭 시 60초간 수중 호흡 + 돌고래의 은총, 재사용 대기 90초 |
| `cyburger` | 싸이버거 | 우클릭 시 체력 8 회복 + 10초간 재생, 소모품 |
| `kyungsoo_soul` | 경수킴님의 영혼 | 우클릭 시 20초간 흡수 체력 II + 저항, 재사용 대기 120초 |
| `dirty_labcoat` | 꼬질꼬질한 실험복 | 입어도 방어력이 오르지 않는 장식용 실험복 |

### 일반 아이템을 얻는 곳

| 아이템 | 얻는 곳 | 한 사람이 받는 개수 |
| :--- | :--- | :--- |
| 미지의 시약 병 | 실험동 화학약품실의 시약장·책상을 우클릭 | 1개 |
| 꼬질꼬질한 실험복 | 실험동 1층 화학세미나실에서 박영교 선생님의 "신나는 설교시간"을 끝까지 들음. 가방이 가득 차면 한 칸 비우고 다시 말을 걸어 수령 | 경기당 1개 |
| 왕사감의 벌점카드 | 본관 4층 면학실 끝의 책장을 우클릭 | 3개 |
| ChatGPT | 본관 3층 정보실의 컴퓨터 화면(검은 유리판)을 우클릭 | 1개 |
| 2kg 아령 | 신관 4층 체육기구실의 상자를 우클릭 (체력단련실 자리가 정해지면 옮김) | 1개 |
| 스키마 | 본관 1층 북카페의 김경민 선생님이 내는 문제 3개를 모두 맞힘 | 1개 |
| 짱@돌 → 가공된 짱@돌 | 본관 2층 암석박편실의 현준쌤에게 받음 → 그 자리에서 끝까지 갊 | 1개 |
| 자스민 꽃과 자스민 티 | 본관 2층 1학년교무실에서 자스민쌤에게 꽃을 받고 한 송이씩 차로 교환 | 꽃 3송이 |
| 자판기 동전과 음료수 | 본관 1층 아벨실에서 김일규 선생님과 숫자 내기를 한 뒤 식당 입구 자판기에 동전 하나를 넣음 | 동전 3개 |
| 헌권쌤의 공감 | 교장선생님 의뢰 (헌권쌤 NPC가 생기면 옮길 예정) | 의뢰 창에 표시 |

완일쌤의 지팡이는 교장선생님에게 막대기 4개와 가죽 1개를 주면 받습니다. 위 표는 [`quest_general_items.yml`](../configs/BetonQuest/QuestPackages/default/quest_general_items.yml)에서 고칩니다.

## 🏫 곰솔제 의뢰 아이템

특수 아이템과 전설 아이템으로 가는 중간 아이템입니다. 학교 NPC 의뢰로만 받습니다. 재료와 제한은 [`festival-quests.yml`](../configs/ishsMinecraftRpg/festival-quests.yml)에 있고, 거점 피해와 경기 속도는 [기획팀_가이드.md](기획팀_가이드.md)의 "의뢰와 경기 속도"에 있습니다.

| 아이템ID | 이름 | 받는 곳 (재료) | 쓰는 곳 |
| :--- | :--- | :--- | :--- |
| `changbong_club_piece` | 이창봉도 봉이다 | 교감선생님 이창봉 (맛있는 라면 1) | 이창봉창봉 |
| `bongchang_spear_piece` | 이봉창도 창이다 | 학생회장 김규원 (학생 1의 서명 1, 학생 2의 서명 1, 학생 3의 서명 1, 학생 4의 서명 1, 학생 5의 서명 1) | 이창봉창봉 |
| `pond_shard` | 박영교의 연못 | TNT 짱 박세린 (유리병 1, 가죽 신발 1) | 박영참도 |
| `hose_shard` | 박영권의 호스 | 왕사감 박영권 (고장난 호스 1) | 박영참도 |
| `ahn_wisdom` | 안지혜이야 | 안지혜 선생님 (이준우의 반성문 1, 박채원의 반성문 1, 조용은의 반성문 1) | 지혜지혜이야~ |
| `park_wisdom` | 박지혜이야 | 박지혜 선생님 (금단의 사진 1) | 지혜지혜이야~ |
| `hanbi_shard` | 조한비의 조각 | WIN 조한비 (검정 양털 1 → 5개) / WIN 조한비 (흰 양털 1) | 블랙홀 |
| `taeung_shard` | 정태웅의 조각 | WIN 정태웅 (검정 양털 1 → 5개) / WIN 정태웅 (흰 양털 1) | 블랙홀 |
| `songhyeon_shard` | 전송현의 조각 | WIN 전송현 (검정 양털 1 → 5개) / WIN 전송현 (흰 양털 1) | 블랙홀 |
| `mystery_ramen_bag` | 의문의 라면 봉지 | 원숭이 (사과 1) | 맛있는 라면 |
| `tasty_ramen` | 맛있는 라면 | 라면이 먹고 싶은 학생 (의문의 라면 봉지 1, 물양동이 1) | 이창봉도 봉이다 |
| `student_1_sign` | 학생 1의 서명 | 학생 1 (없음) | 이봉창도 창이다 |
| `student_2_sign` | 학생 2의 서명 | 학생 2 (없음) | 이봉창도 창이다 |
| `student_3_sign` | 학생 3의 서명 | 학생 3 (없음) | 이봉창도 창이다 |
| `student_4_sign` | 학생 4의 서명 | 학생 4 (없음) | 이봉창도 창이다 |
| `student_5_sign` | 학생 5의 서명 | 학생 5 (없음) | 이봉창도 창이다 |
| `broken_hose` | 고장난 호스 | 축축한 학생 (자갈 1, 흙 1) | 박영권의 호스 |
| `junwoo_apology` | 이준우의 반성문 | 이준우 (종이 1) | 안지혜이야 |
| `chaewon_apology` | 박채원의 반성문 | 박채원 (종이 1) | 안지혜이야 |
| `yongeun_apology` | 조용은의 반성문 | 조용은 (종이 1) | 안지혜이야 |
| `forbidden_photo` | 금단의 사진 | 과외로 돈 맛을 알아버린 10년생 32기 전교 1등 고대 의대 박윤호 (다이아몬드 1) | 박지혜이야 |

이런 아이템의 재질은 우클릭으로 먹거나 설치하거나 물을 채울 수 없는 것만 씁니다. (그런 재질이면 아이템이 바뀌거나 사라집니다)

예전 기획의 특수 자원 7종(`school_ramen` 등)과 특수 아이템 3종(`plu_car`, `plu_element94`, `tnt_nothing`)은 그림과 함께 `items.yml` 맨 아래에 남아 있지만 의뢰로는 얻을 수 없습니다.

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
| `HEAL` | 사용자 체력 회복 | `amount` (2 = 하트 1칸 = 최대 HP의 10%) |
| `POTION` | 포션 효과 부여 | `potion`, `seconds`, `level`, `target`(`SELF`/`TARGET`) |
| `KNOCKBACK` | 맞은 대상을 밀쳐냄 (`HIT` 전용) | `strength`, `lift` |
| `LAUNCH` | 맞은 대상을 위로 띄움 (`HIT` 전용) | `height` |

한 아이템에 `effects`를 여러 개, 한 효과에 `actions`를 여러 개 넣을 수 있습니다. (예: `schema`는 힘과 신속을 한 번에 부여)

위 4가지 동작으로 표현할 수 없는 새로운 종류의 효과(예: 소환, 순간이동)는 코드 추가가 필요합니다.
동작 실행은 [`CustomItemListener.java`](../src/main/java/kr/ishs/raibit/ishsMinecraftRpg/item/CustomItemListener.java), YAML 해석은 [`ItemEffect.java`](../src/main/java/kr/ishs/raibit/ishsMinecraftRpg/item/ItemEffect.java)에 있습니다.
