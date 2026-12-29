# 테스트/축제 서버 준비하기 (자바 + 베드락 + 교육용 에디션)

이 폴더의 스크립트로 Paper 서버를 처음부터 준비합니다. 자바, 베드락(모바일·태블릿·콘솔), **마인크래프트 교육용 에디션** 학생이 같은 서버에서 함께 플레이합니다.
교육용 에디션 지원은 비공식 프로젝트 [EduGeyser](https://github.com/EduGeyser/EduGeyser)를 씁니다. 동작 원리와 위험은 [docs/BEDROCK_EDUCATION.md](../docs/BEDROCK_EDUCATION.md)를 봅니다.

## 1. 필요한 것

| 항목 | 내용 |
|---|---|
| Java | **25 이상** (EduGeyser 가 Java 25 로 빌드됨). 예: [Temurin 25](https://adoptium.net/) |
| 메모리 | 서버에 4GB 이상 (`MEMORY=6G` 로 조절). 에융실 중계를 켜면 6GB 이상 |
| 포트 | 자바 **25565/TCP**, 베드락·교육용 **19132/TCP + 19132/UDP** (교육용은 TCP 가 막히면 접속 실패) |
| Citizens | 자동으로 받을 수 없어 직접 받습니다: <https://ci.citizensnpcs.co/job/Citizens2/> 에서 26.2 를 지원하는 jar 를 받아 `server/manual-plugins/` 에 넣기 (2.0.43-b4231 로 확인) |
| EduGeyser 새 빌드 | 베드락 **26.7x** 기기가 있으면 필요합니다. 아래 [EduGeyser 새 빌드 넣기](#edugeyser-새-빌드-넣기)를 봅니다 |
| 학교 맵 | 건축팀 월드 폴더를 `server/run/world` 로 복사. 백운산은 그 안의 `dimensions/ishsrpg/baegunsan` 에 있습니다 (없으면 새 월드가 생기고 `/축제 설치`로 리허설 섬을 만들 수 있음) |

## 2. 설치 (한 번)

Linux / macOS
```bash
./server/setup.sh --accept-eula      # Minecraft EULA(https://aka.ms/MinecraftEULA)에 동의하는 경우
./server/start.sh
```

Windows (PowerShell 7)
```powershell
pwsh -File server\setup.ps1 -AcceptEula
pwsh -File server\start.ps1
```

`setup` 이 하는 일:
1. Java 25 확인
2. [`plugins.txt`](plugins.txt) 에 고정된 버전을 내려받고 SHA-256 확인
   - Paper 26.2 (build 92), EduGeyser v2.28.0-edu, EduFloodgate v2.2.5-edu.13, ViaVersion 5.12.3, PlaceholderAPI 2.12.3, BetonQuest 3.3.0, MythicMobs 5.14.0
   - `manual-plugins/` 에 같은 이름의 jar 가 있으면 내려받지 않고 그것을 씁니다
3. 이 저장소의 플러그인을 빌드해서 넣기
4. `manual-plugins/` 의 jar(Citizens) 넣기
5. `configs/` 의 기획 설정을 `plugins/` 로 복사 (저장소가 기준 원본)
   - 새 서버 폴더에는 [`defaults/`](defaults) 의 패킷 제한도 넣습니다. 기본 제한이면 통신이 느린 태블릿이 `You are sending too many packets` 로 튕깁니다. 이미 있는 설정 파일은 바꾸지 않습니다
   - `defaults/spigot.yml` 은 [에융실 중계](../tools/broadcast-display/README.md) 계정이 모든 거점을 한꺼번에 볼 수 있게 엔티티 추적 거리를 512 로 늘립니다. 이미 있는 서버에서는 `spigot.yml` 의 `entity-tracking-range` 값을 직접 바꾸고 다시 켭니다
6. `server.properties` 에 `online-mode=true`, `enforce-secure-profile=false` 설정 (베드락·교육용 채팅과 리로스쿨 채팅 입력에 필요)

다시 실행해도 됩니다. 이미 받은 jar 는 건너뛰고, 플러그인과 설정만 새로 넣습니다. 서버 폴더는 `server/run/` (Git 에 올라가지 않음)이고 `--dir 경로` / `-Dir 경로` 로 바꿀 수 있습니다.

### EduGeyser 새 빌드 넣기

정식 릴리스 v2.28.0-edu 는 베드락 26.63 까지만 받습니다. 26.71 기기는 EduGeyser 의 개발 빌드가 있어야 들어올 수 있습니다. 개발 빌드는 GitHub 로그인이 필요해 `setup` 이 대신 받지 못합니다.

```bash
gh run download 49807112764 -R EduGeyser/EduGeyser -n EduGeyser -D edugeyser-build
```

1. 받은 폴더에서 `EduGeyser-Spigot.jar` 를 찾아 `server/manual-plugins/` 에 **이름 그대로** 넣습니다.
2. SHA-256 이 `574ebd970add7f92e637b34892040be2e30a38859d642c464eb2de76b5435e35` 인지 확인합니다. (`sha256sum 파일` / `Get-FileHash 파일`)
3. `setup` 을 다시 실행합니다.

이 빌드(커밋 f0dcdad)는 2027-03-16 까지만 받을 수 있습니다. 그 전에 새 정식 릴리스가 나오면 `plugins.txt` 를 그 버전으로 바꾸고 `manual-plugins/` 의 jar 는 지웁니다.

## 3. 방화벽 / 공유기

```bash
# Ubuntu (ufw)
sudo ufw allow 25565/tcp
sudo ufw allow 19132/tcp
sudo ufw allow 19132/udp
```
```powershell
# Windows (관리자 PowerShell)
New-NetFirewallRule -DisplayName "MC Java" -Direction Inbound -Protocol TCP -LocalPort 25565 -Action Allow
New-NetFirewallRule -DisplayName "MC Bedrock TCP" -Direction Inbound -Protocol TCP -LocalPort 19132 -Action Allow
New-NetFirewallRule -DisplayName "MC Bedrock UDP" -Direction Inbound -Protocol UDP -LocalPort 19132 -Action Allow
```
공유기 뒤라면 같은 포트를 서버 PC 로 포트포워딩합니다.

## 4. 처음 켠 뒤 확인

서버 콘솔에서 아래가 보이면 정상입니다.

| 확인 | 콘솔에 보이는 것 |
|---|---|
| EduFloodgate 연결 | `[Bedrock] floodgate 연결됨 (...). EduFloodgate: 베드락 + 교육용 에디션 지원` |
| 교육용 접속 ID | `[Nethernet] Listening on connection ID: 123456789012345678` (15분마다 다시 출력, `/edu joincode` 로도 확인) |
| Geyser 가 Floodgate 사용 | `plugins/Geyser-Spigot/config.yml` 의 `auth-type` 이 `floodgate` (floodgate 가 있으면 자동) |

## 5. 접속 방법

| 에디션 | 방법 |
|---|---|
| 자바 | **26.2** 로 서버 주소 `서버IP` (포트 25565). 더 낮은 버전으로는 들어올 수 없음 |
| 베드락 | 앱을 최신으로 업데이트한 뒤 서버 추가 → 주소 `서버IP`, 포트 `19132`. 26.71 접속 확인, 26.45 는 접속 실패 |
| 교육용 | Play → Join World → 확인 버튼 옆 **…** → 콘솔의 **Connection ID** 입력 |

교육용 에디션의 다른 방법(학교별 참가 코드, 교육용 서버 목록)은 [docs/BEDROCK_EDUCATION.md](../docs/BEDROCK_EDUCATION.md#접속-방법-더-보기)에 있습니다.

## 6. 버전 고정과 업데이트

- 학교 기기의 교육용 에디션은 자동으로 업데이트됩니다. EduGeyser 가 그 버전을 지원해야 접속됩니다. **축제 1주 전에 학교 기기로 다시 접속해 봅니다.**
- 새 EduGeyser 가 필요하면 [릴리스](https://github.com/EduGeyser/EduGeyser/releases)에서 짝이 되는 EduFloodgate 와 함께 `plugins.txt` 의 주소와 SHA-256 을 바꾸고 `setup` 을 다시 실행합니다.
- 서버 버전(Paper 26.2)은 그대로 두고, 더 새 클라이언트는 ViaVersion 이 받아 줍니다. 학교 맵이 26.2 로 저장되어 있어 서버 버전을 낮출 수 없습니다.
- BetonQuest 의 자동 업데이트는 꺼 두었습니다 (`configs/BetonQuest/config.yml` 의 `updater.automatic`). 켜면 고정한 버전이 서버를 켤 때마다 바뀔 수 있습니다.
