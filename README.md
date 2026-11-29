# Galaxy Watch Touchpad — Air Mouse 1.1

Galaxy Watch를 Android 휴대전화의 무선 터치패드로 사용하는 Kotlin / Jetpack Compose 앱입니다. 워치 앱을 열면 화면 **전체가 터치패드**가 됩니다. 두 번 탭한 뒤 두 번째 터치를 누른 채 밀면 스크롤합니다. v1.1부터 자이로스코프·가속도계·회전 벡터 입력과 센서 보정·모드/시작 버튼을 제거했습니다. 센서를 등록하거나 손목 움직임을 읽지 않습니다.

## 설치와 시작

[개발용 APK·소스 다운로드](https://github.com/GoSang05/Galaxy-Watch-Phone-Controller/releases/tag/v1.1.0-dev)

1. 휴대전화에 `airmouse-mobile-debug.apk`, 워치에 `airmouse-wear-debug.apk`를 설치합니다. 휴대전화 Android 11/API 30 이상, 워치 Wear OS/API 30 이상이 필요합니다. 두 기기는 Galaxy Wearable로 페어링되어 있어야 하며 Google Play 서비스가 필요합니다.
2. 휴대전화 앱의 **커서 제어 설정하기**에서 안내를 읽고 Android 접근성 설정의 **Air Mouse 커서 제어**를 직접 켭니다. Samsung에서는 보통 `접근성 → 설치된 앱`에 있습니다. 앱이 접근성을 자동으로 켜거나 보안 제한을 우회하지 않습니다.
3. 휴대전화 화면 잠금을 풀고 앱의 **입력 수신**을 켭니다.
4. 워치에서 Air Mouse를 엽니다. **연결됨**으로 바뀌면 바로 사용합니다. 별도의 시작 버튼이나 모드 전환은 없습니다.

워치 APK는 PC의 ADB 무선 디버깅으로 설치할 수 있습니다. PC와 워치를 같은 Wi-Fi에 연결한 뒤 개발자 옵션의 무선 디버깅에서 페어링합니다. 페어링 포트와 연결 포트는 서로 다르므로 각 화면의 값을 사용하세요.

```powershell
adb pair WATCH_IP:PAIRING_PORT
adb connect WATCH_IP:CONNECT_PORT
adb -s WATCH_IP:CONNECT_PORT install -r airmouse-wear-debug.apk
adb -s PHONE_SERIAL install -r airmouse-mobile-debug.apk
```

기존 앱 위에 `install -r`로 업데이트하면 설정을 유지합니다. 두 APK는 같은 applicationId(`dev.galaxy.airmouse`)와 같은 인증서여야 Data Layer로 통신합니다. 제공 릴리스의 두 APK를 함께 사용하고 다른 PC/CI의 debug APK와 섞지 마세요. 설치 후 무선 디버깅을 꺼도 앱 통신은 유지됩니다.

## 조작

| 화면 | 조작 | 휴대전화 동작 |
|---|---|---|
| 전체 화면 | 손가락을 밀기 | 상대 커서 이동 |
| 전체 화면 | 한 번 탭 | 클릭 |
| 전체 화면 | 두 번 탭하고 떼기 | 더블클릭 |
| 전체 화면 | 길게 터치 | 길게 누르기 |
| 전체 화면 | 두 번 탭하고 두 번째 터치를 누른 채 아래로 밀기 | 페이지 위쪽으로 스크롤 |
| 전체 화면 | 두 번 탭하고 두 번째 터치를 누른 채 위로 밀기 | 페이지 아래쪽으로 스크롤 |
| 전체 화면 | 두 손가락을 동시에 댄 채 위로 밀기 | 페이지 아래쪽으로 스크롤 |
| 전체 화면 | 두 손가락을 동시에 댄 채 아래로 밀기 | 페이지 위쪽으로 스크롤 |

손가락을 떼고 다시 올리면 그 지점부터 상대 이동을 시작합니다. 두 손가락을 함께 대거나 두 번째 탭을 누른 동안에는 스크롤 상태를 유지하며 커서는 움직이지 않고 가로 움직임은 무시합니다. 두 손가락 중 하나를 떼면 스크롤을 멈추고, 남은 손가락까지 모두 떼면 다음 드래그는 다시 커서를 움직입니다. 스크롤 드래그에서는 클릭·더블클릭·길게 누르기를 보내지 않습니다. 별도의 오른쪽 스크롤바는 없습니다.

휴대전화에서 커서 속도·X/Y 반전·축 교환·크기·모양을 저장할 수 있습니다. 커서 방향/속도 설정은 홀드 스크롤에 영향을 주지 않습니다. 단일 탭은 더블탭 여부를 구분하는 짧은 판정 지연이 있습니다.

워치 앱을 벗어나면 입력·통신 리스너와 화면 유지가 중지됩니다. 연결이 끊기면 휴대전화의 약 2.5초 watchdog가 커서와 입력을 해제합니다. 워치 앱이 계속 열려 있으면 연결 복구 후 다시 준비 상태가 됩니다. 연결이 없는 동안 한 터치를 나중에 재생하지 않습니다.

## 빌드

Android Studio에서 루트 `settings.gradle.kts`를 엽니다. Gradle 9.6.0, AGP 9.5.3, Kotlin 2.4.21, Compose BOM 2026.11.01, Wear Compose Material3 1.7.2, Play services wearable 20.0.1, Coroutines 1.11.0을 고정했습니다. SDK Platform 37.2 / Build Tools 36.0.0, JDK 25에서 빌드합니다. minSdk 30 / targetSdk 36입니다.

`local.properties`에 자신의 SDK 경로를 지정하거나 `ANDROID_HOME`을 설정하세요. 로컬 SDK·서명 키·기기 주소·페어링 코드는 저장소에 포함하지 않습니다.

```powershell
.\gradlew.bat :core:test :mobile:assembleDebug :wear:assembleDebug :mobile:lintDebug :wear:lintDebug :wear:assembleDebugAndroidTest
```

Linux/macOS는 `chmod +x gradlew` 후 `./gradlew`를 사용합니다. 최초 빌드는 공식 Maven/Gradle 저장소 접속이 필요합니다.

- 휴대전화 APK: `mobile/build/outputs/apk/debug/mobile-debug.apk`
- 워치 APK: `wear/build/outputs/apk/debug/wear-debug.apk`
- 단위 테스트: `core/build/reports/tests/test/index.html`
- 워치 UI 테스트: `wear/src/androidTest/.../TouchpadUiTest.kt`
- 패키징: 소스를 커밋한 뒤 `scripts/package.ps1`

GitHub Actions도 동일한 JVM 테스트·두 APK 빌드·Lint를 실행합니다. UI 테스트는 기기/에뮬레이터에서 별도로 실행하며 실제 휴대전화에 입력을 보내지 않는 화면 단위 테스트입니다.

## 구성과 한계

`core`는 프레임별 입력 합산·프로토콜·순번/세션/오래된 입력 검사·화면 경계, `link`는 Wear Data Layer, `wear`는 전체 화면 터치패드와 연결 수명주기, `mobile`은 접근성 커서·제스처·설정을 담당합니다.

실제 Bluetooth HID 마우스 대신 `TYPE_ACCESSIBILITY_OVERLAY`와 `dispatchGesture`를 사용합니다. 호버·우클릭·다중 디스플레이는 지원하지 않습니다. 잠금 화면이나 시스템이 차단하는 화면은 조작하지 않습니다. 스크롤은 커서가 가리키는 지점의 터치 스와이프로 실행되므로 스크롤 가능한 콘텐츠 위에 커서를 두세요. 직접 손가락 터치·다른 접근성 서비스와 제스처가 충돌할 수 있습니다. 체감 지연과 정밀도는 Data Layer 경로와 Android 스케줄링에 영향을 받습니다.

화면 내용을 읽거나 저장하지 않습니다. 이동/클릭은 페어링된 앱 사이의 Google Play 서비스 Data Layer로만 전송하며 분석 서버를 두지 않습니다. 실제 페이지의 절대 스크롤 위치를 읽지 않습니다.

[검증 결과](docs/VALIDATION.md) · [설계](docs/ARCHITECTURE.md) · [실기기 점검표](docs/DEVICE_TEST_PLAN.md)
