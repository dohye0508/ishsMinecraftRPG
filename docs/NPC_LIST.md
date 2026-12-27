# 👥 ISHS RPG NPC 목록

NPC는 [`configs/ishsMinecraftRpg/npcs.yml`](../configs/ishsMinecraftRpg/npcs.yml)에서 관리합니다. 추가와 수정 방법은 [기획팀_가이드.md](기획팀_가이드.md)의 "퀘스트와 NPC 추가"를 참고합니다.

## 현재 NPC

| 키 | 이름 | 위치 | 대화 파일 | 역할 |
| :--- | :--- | :--- | :--- | :--- |
| `principal` | 교장선생님 | 본관 1층 교장실 | `conversations/principal.yml` | 전쟁을 부추기는 최종 통제자. PvP용 일반 아이템 교환 |
| `vice_principal` | 교감선생님 | 본관 1층 현관 | `conversations/vice_principal.yml` | 입학 안내, 전설 아이템 단서 안내, 특수 자원: 교무실 결재 도장 |
| `incheon_science_cat` | 인천과학고양이 (고양이 모습) | 본관 1층 중정 | `conversations/incheon_science_cat.yml` | 학교의 마스코트. 특수 자원: 인곽냥이 발도장 |
| `festival_librarian` | 지혜의 샘 사서 | 본관 1층 지혜의샘 (도서관) | `conversations/festival_librarian.yml` | 전설 조각 둘을 합쳐 줌, 특수 자원: 도서관 낡은 책장 |
| `win_judge` | WIN의 검정 | 본관 1층 무한상상실 | `conversations/win_judge.yml` | WIN 특수 아이템 의뢰 |
| `quasar_observer` | QUASAR 관측부원 | 본관 2층 지구과학실험실Ⅰ | `conversations/quasar_observer.yml` | QUASAR 특수 아이템 의뢰 |
| `tnt_analyst` | TNT 녹물 분석가 | 본관 1층 전자현미경실 | `conversations/tnt_analyst.yml` | TNT 특수 아이템 의뢰 |
| `plu_junk` | 고물상 주인 | 본관 1층 공작실 | `conversations/plu_junk.yml` | PLUTONIUM 특수 아이템 의뢰 |
| `logic_dealer` | LOGIC 로지노 딜러 | 본관 1층 수학실 (필즈실) | `conversations/logic_dealer.yml` | LOGIC 특수 아이템 의뢰 |
| `lottol_teacher` | 은퇴한 선생님 | 본관 1층 북카페 | `conversations/lottol_teacher.yml` | LOTTOL 특수 아이템 의뢰 |
| `lee_changbong` | 이창봉 선생님 | 본관 2층 1학년교무실 | `conversations/lee_changbong.yml` | 전설 조각: 이창봉도 봉이다 (옆 1-4 교실 냄비로 유인하고 교무실에서 가져옴) |
| `kim_gyuwon` | 학생회장 김규원 | 본관 1층 운영위원회실 | `conversations/kim_gyuwon.yml` | 전설 조각: 이봉창도 창이다 |
| `park_yeonggyo` | 박영교 선생님 | 최초 스폰 앞 (연못을 지으면 옮김) | `conversations/park_yeonggyo.yml` | 전설 조각: 연못의 파편 |
| `park_yeonggwon` | 왕사감 박영권 | 기숙사 앞 정원 | `conversations/park_yeonggwon.yml` | 전설 조각: 전설의 호스 파편 |
| `ahn_jihye` | 안지혜 선생님 | 실험동 3층 생물연구실 | `conversations/ahn_jihye.yml` | 전설 조각: 안지혜이야~ |
| `park_jihye` | 박지혜 선생님 | 본관 1층 역사관 | `conversations/park_jihye.yml` | 전설 조각: 박지혜이야~ |
| `ramen_senior` | 야자실 라면 선배 | 본관 4층 면학실 | `conversations/ramen_senior.yml` | 특수 자원: 교실 라면 |
| `pond_keeper` | 생태연못 지킴이 | 최초 스폰 앞 (연못을 지으면 옮김) | `conversations/pond_keeper.yml` | 특수 자원: 연못 물 표본 |
| `lab_assistant` | 화학실 조교 | 실험동 1층 화학실험실 | `conversations/lab_assistant.yml` | 특수 자원: 실험 보고서 |
| `cafeteria_cook` | 급식실 조리사님 | 식당 배식대 | `conversations/cafeteria_cook.yml` | 특수 자원: 급식 우유 |

> 의뢰 창은 NPC에서 7칸 안에서만 열립니다. 사서를 옮기면 옆 독서대(`festival.yml`의 `library`)도 함께 옮깁니다.

## 스킨

- 대부분의 NPC는 `skin`에 적은 마인크래프트 닉네임의 스킨을 씁니다. (없으면 기본 모습)
- `principal`(교장선생님)과 `vice_principal`(교감선생님)은 직접 그린 스킨을 씁니다. 원본 PNG와 생성 스크립트는 [`tools/npc-skins/`](../tools/npc-skins/)에 있고, `npcs.yml`에는 Mojang 서명 값(`skin-texture`, `skin-signature`)이 적혀 있습니다.
- 사람 NPC는 필요하면 `sneaking: true`로 웅크리게 할 수 있습니다. 웅크리면 이름표가 흐려지고 벽 너머로는 보이지 않습니다.
- `vice_principal`은 웅크림 대신 `model: vice_principal`을 씁니다. 플러그인이 여섯 개의 플레이어 머리 큐브로 만드는 전용 체형이라 기본 사람보다 낮고 넓으며 똑바로 서 있습니다. 별도 리소스팩은 필요 없고, 클릭과 대화는 가운데 숨겨진 원래 사람 NPC가 그대로 처리합니다.
- 전용 체형의 머리는 `npcs.yml`의 서명 스킨을 따르고, 몸·팔·다리 스킨과 크기는 플러그인 jar 안 `vice-model.json`에 들어 있습니다. 그래서 이 파일이 들어간 같은 버전의 jar로 서버를 실행해야 합니다. 기본 체형으로 돌리려면 `model` 줄을 지우고 `/설정리로드`를 입력합니다.
- 다른 NPC에 직접 그린 스킨을 넣는 방법은 [기획팀_가이드.md](기획팀_가이드.md)의 "직접 그린 스킨 쓰기"를 참고합니다.

## 삭제된 NPC

행정실장, 7개 동아리 짱·부짱 14명, 1·2학년 사감쌤의 NPC와 대화 파일은 삭제되었습니다. 필요하면 Git 기록(`conversations/` 폴더)에서 복원합니다.
`main.yml`의 퀘스트(`events`, `objectives`)는 남아 있으며 새 NPC 대화에서 시작 이벤트(`start_*_quest`)로 연결할 수 있습니다.
