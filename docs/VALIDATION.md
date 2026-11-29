# 빌드 및 검증 결과

검증일: 2026-11-30 (Asia/Seoul). 기존 프로젝트를 복제하지 않고 새로 구현했습니다.

## 확인한 결과

| 항목 | 결과 |
|---|---|
| 휴대전화 debug APK | 실제 빌드 성공 |
| 워치 debug APK | 실제 빌드 성공 |
| JVM 단위 테스트 | 9개 통과, 실패/오류/건너뜀 0 |
| mobile Android Lint | 오류 0, 경고 10 |
| wear Android Lint | 오류 0, 경고 6 |
| GitHub Actions (Linux) | 동일 앱 소스의 빌드·단위 테스트·양쪽 Lint 성공: [실행 로그](https://github.com/GoSang05/Galaxy-Watch-Phone-Controller/actions/runs/46281542272) |
| 계측 테스트 APK | 컴파일 및 패키징 성공 |
| 휴대전화 에뮬레이터 설치 | 앱·테스트 APK 모두 설치 성공 |
| 앱 실행/설정 영속성 계측 테스트 | AppSmokeTest 1개 통과 (40.617초) |
| Wear OS 6 에뮬레이터 | 설치·전면 Activity 실행·480×480 원형 UI·연결 대기 시 시작 비활성화·감도 변경 및 프로세스 재시작 후 유지 확인 |
| APK 서명 | 두 APK 모두 apksigner 검증 통과, 동일 인증서 |
| 실제 Galaxy Watch8 / Galaxy 휴대전화 | 연결된 실제 ADB 기기 없음, 실기기 미검증 |

성공한 빌드 명령:

```text
gradlew.bat :mobile:assembleDebug :wear:assembleDebug :core:test :mobile:lintDebug :wear:lintDebug :mobile:assembleDebugAndroidTest --console=plain
BUILD SUCCESSFUL in 4m 56s
164 actionable tasks: 117 executed, 47 up-to-date
```

단위 테스트는 프로토콜 왕복·잘못된 입력, stale/future/중복/다른 노드·세션 거부, 명령과 이동 순번 분리, 새 세션, 100,000개 정지 샘플 무드리프트, 즉시 정지·센서 공백, 중력 기준 roll 보정·수직 자세 동결, 보정 시 움직임 거부, 경계·회전 처리를 검증합니다.

Lint 경고는 targetSdk 36 유지, API 31 접근성 메타데이터의 API 30 호환, 자동 검색 capability 문자열/리소스, 백업 규칙 권고, onDraw Path 할당, KTX 사용·RTL 좌표 제안입니다. capability는 Google Play 서비스가 런타임에 읽으므로 제거하면 안 됩니다. 커서는 물리 디스플레이 좌상단 좌표를 의도적으로 사용합니다. 컴파일에는 Slider 구 API 사용, 불필요한 safe call 경고와 native debug symbol strip 안내가 남아 있습니다. 빌드 실패를 숨기기 위해 Lint 오류를 무시하거나 baseline을 만들지 않았습니다.

## 환경과 해결한 오류

- Windows, Android Studio JBR OpenJDK 25.0.4, Gradle 9.6.0, AGP 9.5.3, Kotlin 2.4.21.
- Compose BOM 2026.11.01, Wear Compose Material3 1.7.2, Play services wearable 20.0.1, Coroutines 1.11.0. 공식 Maven 메타데이터로 안정 버전을 확인했습니다.
- 최신 Compose의 compileSdk 요구 사항에 따라 SDK 36에서 37.2로 컴파일 설정을 수정했습니다. minSdk 30 / targetSdk 36을 유지했습니다.
- 느린 SDK 다운로드를 공식 URL 분할 다운로드로 복구하고 공식 SHA-1과 비교했습니다. 수동 설치 플랫폼의 패키지 메타데이터 네임스페이스 오류를 수정했습니다. 로컬 `work/android-sdk`는 검증 플랫폼과 기존 SDK 도구를 참조하며 소스 배포에는 포함하지 않습니다.
- wear 모듈에서 다른 모듈의 nullable 속성을 직접 smart cast하던 컴파일 오류를 지역 변수로 수정했습니다.
- GitHub CI에서 제거된 SDK `tools` 패키지를 요청하던 구성을 수정하고, 현재 SDK를 지원하는 setup-android v4로 갱신한 뒤 Linux 원격 빌드까지 성공했습니다.
- 두 APK와 계측 APK를 실제 컴파일하고 서명했습니다. 제공 바이너리는 같은 debug 키를 사용하며 개인 릴리스 서명 키는 포함하지 않습니다.

## 에뮬레이터와 미검증 범위

휴대전화는 공식 Android 17 API 37.1 Google Play 16KB x86_64 이미지와 WHPX/SwiftShader로 실행했습니다. 초기 부팅이 약 242초 걸렸고, System UI의 ANR 및 UIAutomation null root 문제가 반복되었습니다. 앱 자체의 AndroidRuntime 크래시는 관찰하지 않았으며 앱 실행·설정 저장 테스트는 통과했습니다. 이 이미지에서의 지연을 실제 Galaxy 성능으로 해석할 수 없습니다.

워치는 공식 Wear OS 6(API 36) signed x86_64 이미지, 480×480 원형 디스플레이, WHPX/SwiftShader를 사용했습니다. 실제 APK 설치와 cold/hot 실행, 연결 대기 화면·배터리·비활성 시작 버튼·스크롤 가능한 감도/보정 화면을 확인했습니다. 감도를 1.0×에서 1.1×로 바꾼 뒤 프로세스를 종료·재실행하고 UI XML에서 1.1× 유지를 검사해 통과했습니다. 앱 AndroidRuntime 크래시는 관찰하지 않았습니다. 화면 캡처와 실행 로그를 결과물에 포함합니다. 두 에뮬레이터를 Data Layer로 페어링한 테스트는 수행하지 않았습니다.

접근성 제스처 계측 테스트 `AccessibilityGestureTest`는 작성·컴파일했습니다. 정상 Android 접근성 설정 UI에서 서비스를 활성화한 후, 터치를 받는 별도 View에 단일 탭·더블클릭·700ms 길게 누르기·연속 드래그 down/move/up을 검증하도록 되어 있습니다. 이번 휴대전화 이미지에서 설정 UI가 불안정해 이 테스트의 실제 실행·통과는 확인하지 못했습니다. 서비스가 활성화되지 않은 환경에서는 이 테스트는 건너뜁니다. 테스트가 자동으로 접근성 권한을 켜거나 보안 설정을 변경하지 않습니다.

**실기기 Data Layer 페어링, 패킷 지연·손실, Watch8 센서 축/감각, 다른 앱에서의 접근성 클릭·스크롤·드래그, 회전 후 실제 화면 좌표, 잠금·네트워크 단절·서비스 종료 동작과 배터리 사용량은 미검증입니다.** 코드는 구현되어 있지만 빌드/로직 테스트만으로 실기기 품질을 보장하지 않습니다. [실기기 점검표](DEVICE_TEST_PLAN.md)를 완료해야 일상 사용에 적합한지 판단할 수 있습니다.

## 재실행

```powershell
.\gradlew.bat :core:test :mobile:assembleDebug :wear:assembleDebug :mobile:lintDebug :wear:lintDebug
adb -s PHONE_SERIAL install -r mobile/build/outputs/apk/debug/mobile-debug.apk
adb -s PHONE_SERIAL install -r mobile/build/outputs/apk/androidTest/debug/mobile-debug-androidTest.apk
# 계측 APK 생성이 필요하면 :mobile:assembleDebugAndroidTest 실행
adb -s PHONE_SERIAL shell am instrument -w -e class dev.galaxy.airmouse.mobile.AppSmokeTest dev.galaxy.airmouse.test/androidx.test.runner.AndroidJUnitRunner
# 에뮬레이터의 Android 설정에서 접근성을 직접 켠 후에만:
adb -s PHONE_SERIAL shell am instrument -w -e class dev.galaxy.airmouse.mobile.AccessibilityGestureTest dev.galaxy.airmouse.test/androidx.test.runner.AndroidJUnitRunner
```

두 APK의 인증서 SHA-256:

```text
887a580d6ec3323bf5003ac8ad43d722a0c2c9a5c483c39e929da66b4fbc678c
```

다운로드 파일 SHA-256은 결과물의 `SHA256SUMS.txt`를 확인하세요. `reports`에는 실제 빌드 로그, JVM 테스트 XML, Lint HTML, 서명 검증 및 휴대전화 계측 테스트 로그를 보관합니다.
