# 에융실 중계 PC 설정

중계 전용 Fabric 26.2 프로필에서만 사용하세요. 접속할 때 나오는 "대화 메시지를 검증할 수 없습니다" 안내를 화면 대신 클라이언트 로그에 남깁니다. 이 프로필로 접속하는 모든 서버에 적용됩니다. 채팅 검증 설정과 다른 알림은 그대로 유지합니다.

Java 25 환경에서 마인크래프트 26.2 클라이언트와 Fabric Loader에 포함된 Mixin 라이브러리 경로를 지정합니다. 두 파일의 절대 경로를 사용하세요.

```sh
./tools/broadcast-display/build.sh /path/to/26.2.jar /path/to/sponge-mixin.jar
```

생성한 `tools/broadcast-display/build/ishsrpg-display.jar`를 중계 프로필의 `mods` 폴더에 넣고 실행하세요. 제거하려면 게임을 닫고 이 파일만 빼세요. 자동 카메라와 픽셀 자막은 이 모드 없이도 사용할 수 있습니다.
