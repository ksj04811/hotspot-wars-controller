# 설치

## 서버

1. 참가자 휴대폰에서 접속할 수 있는 Windows 또는 Linux 컴퓨터에 Java 17 이상을 설치하고 `controller-server.jar`를 복사합니다.
2. 서버에서 `java -jar controller-server.jar 8080`을 실행합니다. 경기 상태는 실행한 폴더의 `controller-server-state.properties`에 저장됩니다. 다음 실행에도 같은 파일을 사용하세요.
3. 서버의 8080번 포트를 열고, 참가자 휴대폰에서 서버 주소에 접속할 수 있게 설정합니다. 같은 로컬 네트워크에서 시험할 때는 `http://서버-IP:8080`, 다른 네트워크에서도 참가할 때는 공개 주소와 HTTPS 프록시를 사용합니다.
4. 서버 실행 화면에 나온 **경기 코드**와 **거점 담당자 PIN**을 기록합니다.

## 휴대폰

1. Android 11 이상 휴대폰에 `controller.apk`를 복사해 설치합니다. 설치가 차단되면 해당 파일 관리자나 브라우저의 **알 수 없는 앱 설치 허용**을 켭니다.
2. 휴대폰의 Wi-Fi와 위치 기능을 켜고, 앱에서 요청하는 **정확한 위치**, **근처 기기**, **알림** 권한을 허용합니다.
3. 앱에 서버 주소와 경기 코드, 이름, 역할, 팀 및 번호를 입력합니다. 거점 담당자는 서버 실행 화면의 PIN도 입력합니다.

## 소스에서 빌드

Java 17, Android SDK 36을 설치한 뒤 프로젝트 폴더에서 `gradlew.bat :app:assembleDebug :server:jar`를 실행합니다. Windows가 아닌 환경에서는 `./gradlew`를 사용합니다. 결과 파일은 `app/build/outputs/apk/debug/app-debug.apk`와 `server/build/libs/server.jar`입니다.

## 설치 가능 기기

Android 11 이상이 설치된 Wi-Fi 지원 휴대폰에 설치할 수 있습니다. 대표적으로 삼성 갤럭시 S21 이후, 갤럭시 A5x 계열 A53 이후, 갤럭시 Z Flip3 이후, 구글 Pixel 6 이후 기기가 해당합니다.

경기에서 핫스팟을 켠 채 다른 Wi-Fi에 연결하려면 두 기능의 동시 사용을 지원해야 합니다. 이 기능은 기기별로 다르며, [Pixel 7a는 지원하지 않습니다](https://support.google.com/pixelphone/answer/6183600).
