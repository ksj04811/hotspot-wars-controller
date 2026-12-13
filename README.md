# 설치

## 서버

1. 서버로 사용할 Windows 또는 Linux 컴퓨터에 Java 17 이상을 설치합니다. 터미널에서 `java -version`을 실행해 버전이 17 이상인지 확인하세요.
2. 서버 컴퓨터에 폴더를 만들고 `controller-server.jar`를 복사합니다. 예를 들어 Windows는 `C:\hotspot-wars`, Linux는 `~/hotspot-wars`를 사용할 수 있습니다.
3. 터미널에서 JAR 파일이 있는 폴더로 이동해 서버를 실행합니다. `8080`은 서버 포트이며, 터미널을 닫으면 서버도 종료됩니다.

   Windows PowerShell:

   ```powershell
   cd C:\hotspot-wars
   java -jar .\controller-server.jar 8080
   ```

   Linux:

   ```bash
   cd ~/hotspot-wars
   java -jar ./controller-server.jar 8080
   ```

4. 실행 화면에 표시된 **경기 코드**와 **거점 담당자 PIN**을 기록합니다. 경기 상태와 참가 인증 정보는 실행 폴더의 `controller-server-state.properties`에 저장되므로, 서버를 다시 열 때 같은 폴더에서 실행하고 이 파일은 외부에 공개하지 마세요.
5. 서버 컴퓨터의 브라우저에서 `http://localhost:8080/api/health`를 열어 `status=ok`가 보이는지 확인합니다.
6. **같은 로컬 네트워크에서 시험할 때:** Windows에서는 `ipconfig`, Linux에서는 `hostname -I`로 서버의 내부 IP 주소를 확인합니다. 서버 컴퓨터의 방화벽에서 TCP 8080 인바운드 연결을 허용한 뒤, 휴대폰 브라우저에서 `http://서버-IP:8080/api/health`를 열어 봅니다. 앱에는 `/api/health`를 뺀 `http://서버-IP:8080`을 입력합니다.
7. **실제 경기처럼 여러 핫스팟과 모바일 데이터를 오갈 때:** 모든 휴대폰에서 접속 가능한 인터넷 서버에 JAR을 실행하고, 공개 도메인의 HTTPS 주소를 서버의 8080번 포트로 전달하는 프록시를 설정합니다. 휴대폰 브라우저에서 `https://서버-도메인/api/health`가 열리면 앱에는 `https://서버-도메인`을 입력합니다. 로컬 네트워크의 내부 IP 주소는 다른 핫스팟이나 모바일 데이터에서 접속할 수 없습니다.

## 휴대폰

1. Android 11 이상 휴대폰에 `controller.apk`를 복사해 설치합니다. 설치가 차단되면 해당 파일 관리자나 브라우저의 **알 수 없는 앱 설치 허용**을 켭니다.
2. 휴대폰의 Wi-Fi와 위치 기능을 켜고, 앱에서 요청하는 **정확한 위치**, **근처 기기**, **알림** 권한을 허용합니다.
3. 앱에 서버 주소와 경기 코드, 이름, 역할, 팀 및 번호를 입력합니다. 거점 담당자는 서버 실행 화면의 PIN도 입력합니다.

## 소스에서 빌드

Java 17, Android SDK 36을 설치한 뒤 프로젝트 폴더에서 `gradlew.bat :app:assembleDebug :server:jar`를 실행합니다. Windows가 아닌 환경에서는 `./gradlew`를 사용합니다. 결과 파일은 `app/build/outputs/apk/debug/app-debug.apk`와 `server/build/libs/server.jar`입니다.

## 설치 가능 기기

Android 11 이상이 설치된 Wi-Fi 지원 휴대폰에 설치할 수 있습니다. 대표적으로 삼성 갤럭시 S21 이후, 갤럭시 A5x 계열 A53 이후, 갤럭시 Z Flip3 이후, 구글 Pixel 6 이후 기기가 해당합니다.

경기에서 핫스팟을 켠 채 다른 Wi-Fi에 연결하려면 두 기능의 동시 사용을 지원해야 합니다. 이 기능은 기기별로 다르며, [Pixel 7a는 지원하지 않습니다](https://support.google.com/pixelphone/answer/6183600).
