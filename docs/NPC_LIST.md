# 👥 ISHS RPG NPC 목록

NPC는 [`configs/ishsMinecraftRpg/npcs.yml`](../configs/ishsMinecraftRpg/npcs.yml)에서 관리합니다. 추가와 수정 방법은 [기획팀_가이드.md](기획팀_가이드.md)의 "퀘스트와 NPC 추가"를 참고합니다.

## 현재 NPC

| 키 | 이름 | 대화 파일 | 역할 |
| :--- | :--- | :--- | :--- |
| `principal` | 교장선생님 | `conversations/principal.yml` | 전쟁을 부추기는 최종 통제자. PvP용 일반 아이템 교환 |
| `vice_principal` | 교감선생님 | `conversations/vice_principal.yml` | 입학 안내, 전설 아이템 단서 안내, 특수 자원: 교무실 결재 도장 |
| `incheon_science_cat` | 인천과학고양이 (고양이 모습) | `conversations/incheon_science_cat.yml` | 학교의 마스코트. 특수 자원: 인곽냥이 발도장 |
| `festival_librarian` | 지혜의 샘 사서 | `conversations/festival_librarian.yml` | 전설 조각 둘을 합쳐 줌, 특수 자원: 도서관 낡은 책장 |
| `win_judge` | WIN의 검정 | `conversations/win_judge.yml` | WIN 특수 아이템 의뢰 |
| `quasar_observer` | QUASAR 관측부원 | `conversations/quasar_observer.yml` | QUASAR 특수 아이템 의뢰 |
| `tnt_analyst` | TNT 녹물 분석가 | `conversations/tnt_analyst.yml` | TNT 특수 아이템 의뢰 |
| `plu_junk` | 고물상 주인 | `conversations/plu_junk.yml` | PLUTONIUM 특수 아이템 의뢰 |
| `logic_dealer` | LOGIC 로지노 딜러 | `conversations/logic_dealer.yml` | LOGIC 특수 아이템 의뢰 |
| `lottol_teacher` | 은퇴한 선생님 | `conversations/lottol_teacher.yml` | LOTTOL 특수 아이템 의뢰 |
| `lee_changbong` | 이창봉 선생님 | `conversations/lee_changbong.yml` | 전설 조각: 이창봉도 봉이다 |
| `kim_gyuwon` | 학생회장 김규원 | `conversations/kim_gyuwon.yml` | 전설 조각: 이봉창도 창이다 |
| `park_yeonggyo` | 박영교 선생님 | `conversations/park_yeonggyo.yml` | 전설 조각: 연못의 파편 |
| `park_yeonggwon` | 왕사감 박영권 | `conversations/park_yeonggwon.yml` | 전설 조각: 전설의 호스 파편 |
| `ahn_jihye` | 안지혜 선생님 | `conversations/ahn_jihye.yml` | 전설 조각: 안지혜이야~ |
| `park_jihye` | 박지혜 선생님 | `conversations/park_jihye.yml` | 전설 조각: 박지혜이야~ |
| `ramen_senior` | 야자실 라면 선배 | `conversations/ramen_senior.yml` | 특수 자원: 교실 라면 |
| `pond_keeper` | 생태연못 지킴이 | `conversations/pond_keeper.yml` | 특수 자원: 연못 물 표본 |
| `lab_assistant` | 화학실 조교 | `conversations/lab_assistant.yml` | 특수 자원: 실험 보고서 |
| `cafeteria_cook` | 급식실 조리사님 | `conversations/cafeteria_cook.yml` | 특수 자원: 급식 우유 |

> 좌표는 임시값입니다. 최초 스폰 근처에 두었으니 실제 위치로 고칩니다.

## 삭제된 NPC

행정실장, 7개 동아리 짱·부짱 14명, 1·2학년 사감쌤의 NPC와 대화 파일은 삭제되었습니다. 필요하면 Git 기록(`conversations/` 폴더)에서 복원합니다.
`main.yml`의 퀘스트(`events`, `objectives`)는 남아 있으며 새 NPC 대화에서 시작 이벤트(`start_*_quest`)로 연결할 수 있습니다.
