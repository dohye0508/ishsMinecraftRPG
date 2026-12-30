# 켜진 서버의 코드 바꾸기

플러그인 코드를 고친 뒤 서버를 끄지 않고 넣습니다. 메서드 안의 내용을 바꾼 경우에만 됩니다. 클래스, 메서드, 필드가 늘거나 줄었으면 아무것도 바꾸지 않고 알려 줍니다.

서버 컴퓨터의 저장소 폴더에서, 서버를 켠 자바와 같은 JDK로 실행합니다. JDK가 다르면 고치지 않은 클래스까지 바뀐 것으로 보일 수 있습니다.

```powershell
./gradlew build
javac -encoding UTF-8 -d build/live-patch tools/live-patch/LivePatch.java
java -cp build/live-patch LivePatch check C:\서버폴더 build\libs\ishsMinecraftRpg-1.0-SNAPSHOT.jar
java -cp build/live-patch LivePatch apply C:\서버폴더 build\libs\ishsMinecraftRpg-1.0-SNAPSHOT.jar
```

`check`는 바뀔 클래스만 보여 줍니다. `apply`는 코드를 바꾸고, 다음에 서버를 켤 때도 이어지도록 새 jar를 `plugins/update`에 넣습니다. 서버가 여러 개 켜져 있으면 맨 뒤에 PID를 적습니다.

- 서버를 다른 계정(작업 스케줄러 등)으로 켰다면 관리자 권한 창에서 실행합니다.
- 서버를 켤 때 한 번만 도는 코드(명령어 등록, 반복 작업 시작)는 바꿔도 다시 돌지 않습니다.
