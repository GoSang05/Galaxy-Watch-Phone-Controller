# Galaxy Watch Air Mouse

Galaxy Watch8(Wear OS 6)의 손목 회전으로 Android 휴대전화에 접근성 기반 가상 커서를 표시하고 터치 제스처를 실행하는 Kotlin / Jetpack Compose 앱입니다. 현재 디렉터리에서 새로 작성했으며 기존 앱·프로젝트 코드를 가져오지 않았습니다.

> 물리 마우스/HID 드라이버가 아닙니다. 설치 가능한 개발용 APK와 실제 Galaxy Watch8에서의 품질 검증은 구분해야 합니다. 정확한 검증 결과는 [검증 보고서](docs/VALIDATION.md)를 확인하세요.

## 설치

[GitHub 개발용 APK 다운로드](https://github.com/GoSang05/Galaxy-Watch-Phone-Controller/releases/tag/v1.0.0-dev)에서 두 APK를 받을 수 있습니다.

휴대전화: Android 11(API 30) 이상, Google Play 서비스와 Galaxy Wearable 페어링 필요. 워치: Wear OS 3(API 30) 이상, 주 대상은 Watch8 / Wear OS 6입니다.

1. 휴대전화에 `airmouse-mobile-debug.apk`를 설치합니다.
2. 워치 개발자 옵션에서 무선 디버깅을 켜고 PC와 페어링한 뒤 `airmouse-wear-debug.apk`를 설치합니다. 아래 명령의 주소와 포트는 워치 화면의 값을 사용합니다. 페어링 포트와 연결 포트는 다릅니다.

```powershell
adb pair WATCH_IP:PAIRING_PORT
adb connect WATCH_IP:DEBUG_PORT
adb devices -l
adb -s PHONE_SERIAL install -r airmouse-mobile-debug.apk
adb -s WATCH_IP:DEBUG_PORT install -r airmouse-wear-debug.apk
```

3. 휴대전화 앱 → **커서 제어 설정하기** → 안내 동의 → Android 접근성 설정에서 **Air Mouse 커서 제어**를 직접 활성화합니다. Samsung에서는 보통 `설정 → 접근성 → 설치된 앱`에 있습니다.
4. 사이드로드 앱의 접근성 활성화가 Android의 제한된 설정에 의해 차단되면 OS가 제공하는 앱 정보 화면의 제한된 설정 허용 절차를 사용합니다. 앱이 이 제한을 우회하거나 접근성을 자동 활성화하지 않습니다.
5. 휴대전화 화면 잠금을 풀고 앱의 **입력 수신**을 켭니다.
6. 워치에서 Air Mouse를 열고 **연결됨 / 준비 완료**를 확인한 뒤 **시작**을 누릅니다.

두 APK의 applicationId(`dev.galaxy.airmouse`)와 서명 인증서가 같아야 Data Layer로 통신합니다. 제공 APK는 같은 환경의 debug 키로 서명됩니다. 다른 PC에서 다시 빌드한 APK와 섞지 마세요. 서명이 다르면 기존 앱 제거 또는 같은 키를 이용한 재빌드가 필요합니다. 제거 시 설정이 초기화됩니다.

## 사용법

- 워치 상단 가장자리를 전방으로 향하게 하고 화면은 대략 위쪽을 보게 합니다. **손목 포인터**에서 좌우·상하 회전으로 이동합니다. 시계를 수직으로 세운 불안정한 자세에서는 이동을 멈춥니다.
- 큰 클릭 영역: 한 번 탭 = 클릭, 두 번 탭 = 더블클릭, 길게 터치 = 휴대전화 길게 누르기. 더블탭 구분을 위해 단일 탭에는 Compose의 탭 판정 지연이 있습니다.
- **드래그 잡기** → 손목 또는 터치패드로 이동 → **드래그 놓기**. 안전을 위해 드래그는 최대 30초입니다.
- **손목 스크롤**에서 손목을 움직이면 커서가 가리키는 지점에서 스와이프합니다. 화면 끝에서는 커서를 먼저 중앙으로 옮기세요.
- **터치패드**에서 클릭 영역을 손가락으로 밀어 보조 입력을 사용합니다. 이 모드에서는 자이로 입력을 중지합니다.
- **센서 보정**을 누르고 손목을 1.5초 이상 가만히 둡니다. 움직임이 감지되면 측정 구간을 다시 시작하며, 12초 안에 완료하지 못하면 기존 보정값을 유지합니다.
- 휴대전화: 속도, 워치 기본 감도, X/Y 반전, 축 교환, 데드존, 커서 크기·화살표/원/십자선 선택. 워치 감도는 휴대전화 기본 감도에 곱해지는 추가 배율입니다.
- **정지**, 워치 앱 화면 이탈, 휴대전화 잠금·입력 수신 중지, 연결 응답 중단 시 입력을 중지합니다. 연결 응답 중단의 휴대전화 안전 정지는 최대 약 2.6초입니다. 재연결 후 다시 시작을 눌러야 합니다.
- 워치는 활성 상태에서 화면을 계속 켭니다. 사용 후 정지하면 센서가 해제되고 화면 유지도 해제됩니다. 앱을 나가면 통신 리스너까지 해제됩니다.

## 빌드

Android Studio에서 저장소 루트의 `settings.gradle.kts`를 엽니다. JDK 25(이 환경의 Android Studio JBR), Android SDK Platform 37.2, Build Tools 36.0.0이 필요합니다. Gradle 9.6.0 / AGP 9.5.3 / Kotlin 2.4.21 / Compose BOM 2026.11.01 / Wear Compose Material3 1.7.2 / Play services wearable 20.0.1을 고정했습니다. 컴파일 SDK 37.2와 실행 대상(targetSdk 36)은 별개입니다.

`local.properties`에 로컬 SDK 경로를 설정하거나 `ANDROID_HOME`을 지정하세요. SDK·서명 키·토큰은 저장소에 포함하지 않습니다.

```powershell
.\gradlew.bat :core:test :mobile:assembleDebug :wear:assembleDebug :mobile:lintDebug :wear:lintDebug
```

macOS/Linux에서는 `chmod +x gradlew` 후 `./gradlew`를 사용합니다. 처음에는 공식 Google Maven / Maven Central / Gradle 서버 접근이 필요합니다.

생성 위치:

- `mobile/build/outputs/apk/debug/mobile-debug.apk`
- `wear/build/outputs/apk/debug/wear-debug.apk`
- `core/build/reports/tests/test/index.html`
- 각 앱의 `build/reports/lint-results-debug.html`

릴리스 배포 시 두 모듈에 동일한 개인 릴리스 키를 별도로 설정하세요. 제공 debug APK는 Play Store 배포용이 아닙니다. GitHub Actions는 같은 빌드·테스트·Lint를 실행하며 APK를 artifact로 보관합니다.

## 구현과 구조

| 모듈 | 책임 |
|---|---|
| `core` | 52바이트 프로토콜, 세션·순번·유효 시간 검사, 상대 회전 입력, 정지 보정, 경계 처리; Android 없는 JVM 테스트 |
| `link` | CapabilityClient 발견, MessageClient 송수신, 기기 선택, 수명주기·오류 처리 |
| `wear` | 센서 융합 입력, 100Hz 자이로/50Hz 전송 상한, 보정, 클릭 명령 확인·재시도, 원형 UI·터치패드 |
| `mobile` | 사용자 동의 안내·설정 저장, AccessibilityService, 비접촉 오버레이, 직렬 제스처·연속 드래그 |

[설계 상세](docs/ARCHITECTURE.md)와 [실기기 점검표](docs/DEVICE_TEST_PLAN.md)를 함께 제공합니다.

## 제한 사항

- 시스템 마우스 포인터, hover, 우클릭, 다중 디스플레이, PC 제어는 지원하지 않습니다. 주 디스플레이의 터치 제스처를 대신 실행합니다.
- 잠금 화면·화면 꺼짐에서는 동작하지 않습니다. 앱/시스템 보안 정책으로 차단된 화면은 조작할 수 없습니다. 시스템 보안 제한을 우회하지 않습니다.
- 실제 손가락 터치와 접근성 제스처가 동시에 실행되면 Android가 제스처를 취소할 수 있습니다. 다른 접근성 앱·확대 기능과의 조합은 기기별 검증이 필요합니다.
- 드래그는 64ms 연속 stroke로 갱신합니다. Data Layer와 Android 제스처 스케줄링 지연이 추가되며 하드웨어 마우스 수준의 지연을 보장하지 않습니다.
- 근거리 노드를 우선 선택합니다. 원격/클라우드 경유 연결은 지연이 커질 수 있으며 250ms를 초과한 입력은 버립니다. 시계 차이는 왕복 지연을 이용해 추정하므로 비대칭 지연에 의한 오차가 남습니다.
- 중력 기반 자세 보정은 손목의 모든 자세를 완벽히 해석하지 못합니다. Watch8 실측 축 방향과 감도 튜닝이 필요하며 반전·축 교환 설정을 제공합니다.
- 서비스는 화면 내용을 읽지 않습니다. 배터리·센서·이동 데이터는 외부 분석 서버로 보내거나 기록하지 않습니다. 전송은 Google Play 서비스 Data Layer를 통하므로 연결 경로 자체는 플랫폼이 관리합니다.

## 공식 API 근거

- [Wear OS Data Layer 개요](https://developer.android.com/training/wearables/data/overview)
- [Data Layer 클라이언트 선택](https://developer.android.com/training/wearables/data/client-types)
- [Android 모션 센서](https://developer.android.com/develop/sensors-and-location/sensors/sensors_motion)
- [접근성 서비스와 제스처](https://developer.android.com/guide/topics/ui/accessibility/service)
- [연속 StrokeDescription](https://developer.android.com/reference/android/accessibilityservice/GestureDescription.StrokeDescription)
- [Compose BOM](https://developer.android.com/develop/ui/compose/bom)
