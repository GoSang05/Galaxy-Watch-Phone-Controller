# Galaxy Watch Touchpad — Air Mouse 1.3.2

Galaxy Watch8을 휴대전화·갤럭시탭·Windows PC의 무선 터치패드로 사용하는 Kotlin / Compose 앱입니다. **자이로·가속도계 등 센서는 사용하지 않습니다.** 워치 화면 전체가 터치패드이며, 앱을 벗어나면 입력을 중지합니다.

## 이번 버전

**1.3.2 폰 업데이트:** 로컬 접근성 드래그가 정지 직후 취소되던 문제를 수정했습니다. 멈춘 동안에는 눌린 터치를 그대로 유지하고, 이동하거나 뗄 때만 터치를 이어 보냅니다. 화면 픽셀보다 작은 변화도 잘못된 연속 터치를 만들지 않게 처리했습니다. 실제 Galaxy S24에서 4개 터치 회귀 시나리오와 워치→Data Layer→폰의 드래그 전달을 확인했습니다. 폰 APK는 1.3.2이고 변경 없는 워치 APK는 1.3.1입니다. 같은 로컬 인증서로 서명했으며 서로 호환됩니다.

| 워치 조작 | Android 휴대전화·탭 | Windows PC |
|---|---|---|
| 한 손가락 이동 | 접근성 커서 이동 | Windows 기본 마우스 이동 |
| 천천히 / 빠르게 이동 | 정밀 이동 / 더 큰 이동 거리 | 동일, Windows 마우스 설정도 적용 |
| 탭 / 더블탭 | 클릭 / 더블클릭 | 클릭 / 더블클릭 |
| 길게 누르기 | 700 ms 길게 누르기 | 우클릭 |
| 두 손가락을 함께 이동 | 가로·세로·대각선 스크롤 | 가로·세로 휠 |
| 두 손가락 벌리기 / 모으기 | 커서 근처 두 점 터치로 확대 / 축소 | Ctrl+휠 확대 / 축소 |
| 더블탭 후 두 번째 터치를 누른 채 이동 | 누른 상태로 드래그 | 왼쪽 버튼 드래그 (Multi Control에도 전달) |
| 오른쪽 가장자리에서 왼쪽으로 밀기 | Android 뒤로 가기 | Alt+← |
| 아래 가장자리에서 위로 밀고 0.35초 멈추기 | Android 최근 앱 | Win+Tab 작업 보기 |

워치에는 메뉴·기기 선택 버튼이 없습니다. 조작 대상은 휴대전화 앱의 **연결 기기**에서 선택합니다.

**하단 바 잡아 올리기:** 폰·탭의 하단 바에 커서를 둔 뒤, 워치를 한 번 탭하고 다시 누른 채 위로 움직이세요. 위로 조금 올린 상태에서 손가락을 떼지 않고 잠깐 멈춘 다음 놓습니다. 두 번째 접촉을 유지하면 버튼이 눌린 상태이며, 손을 떼면 해제합니다. 짧게 두 번 탭하고 모두 떼는 일반 더블클릭과 구분합니다. 1.3.1부터 이 동작을 휠 스크롤 대신 실제 드래그로 전송합니다. 두 손가락 스크롤 방향은 유지합니다. Multi Control이 Android 하단 시스템 바의 마우스 드래그를 처리하는지는 One UI에서 실제 확인해야 합니다.

1.3.1은 이동 시작 문턱을 중앙에서 2dp로 줄이고 전송 대기를 20ms에서 10ms로 줄였습니다. 전송 중 이동을 버리던 대신 최신 80ms 이내의 이동을 제한된 버퍼에 합산하고, 버튼 누름·이동·해제를 한 송신 작업에서 순서대로 보냅니다. 중간 속도의 가속 반응을 높이고 최고 속도의 증폭을 낮춰 Windows 가속과 중첩될 때의 과도한 움직임을 줄였습니다. 이는 코드상의 조정이며 전체 경로의 실제 지연 감소를 계측한 수치는 아닙니다.

세 손가락 제스처는 제거했습니다. 가장자리에서 시작해 안쪽으로 밀어야 탐색으로 인식하며, 중앙에서 시작한 일반 이동은 유지합니다. 아래쪽 제스처는 밀고 멈춰야 실행되므로 빠르게 올렸다 떼면 최근 앱을 열지 않습니다.

**위로 밀면 페이지 아래쪽으로**, 왼쪽으로 밀면 콘텐츠 오른쪽 방향으로 스크롤합니다. 핀치와 스크롤은 시작 움직임을 보고 구분하며 손가락을 뗄 때까지 모드를 유지합니다. 한 손가락만 남으면 남은 접촉을 무시해 커서가 갑자기 움직이거나 클릭되지 않게 합니다.

휴대전화의 ‘커서 속도’는 전체 이동 배율이며, 커서 가속은 손가락의 실제 이동 속도(dp/s)로 계산합니다. 스크롤·핀치는 이 가속과 축 반전의 영향을 받지 않습니다.

## 휴대전화와 워치 설치

전달된 `outputs` 폴더의 파일을 사용하세요.

- `airmouse-mobile-debug.apk`: Galaxy 휴대전화 **및 갤럭시탭**용. Android 11/API 30 이상.
- `airmouse-wear-debug.apk`: Galaxy Watch8 / Wear OS용. API 30 이상.
- `GalaxyWatchTouchpadReceiver.exe`: Windows 10/11 x64 수신기. Python 설치 불필요.
- `GalaxyWatchAirMouse-source.zip`: Android Studio 프로젝트와 Windows 소스.

1. 휴대전화·워치에 각각 APK를 설치하고 Galaxy Wearable에서 페어링합니다.
2. 휴대전화 Air Mouse → **커서 제어 설정하기**에서 안내를 읽고 **접근성 → 설치된 앱 → Air Mouse 커서 제어**를 직접 켭니다. 앱이 접근성을 자동으로 켜지 않습니다.
3. 휴대전화 잠금을 풀고 **입력 수신**을 켭니다. ‘이 기기를 수신기로 사용’은 휴대전화에서는 꺼 둡니다.
4. 워치에서 Air Mouse를 열고 ‘휴대전화 · 연결됨’을 확인합니다.
5. 최근 앱은 **워치 아래 가장자리에서 위로 밀고 0.35초 멈추기**, 뒤로는 **오른쪽 가장자리에서 왼쪽으로 밀기**입니다. 가상 커서를 폰 하단에 옮기는 것만으로 시스템 스와이프가 재현되지는 않습니다.

무선 디버깅 설치 예시입니다. IP·포트는 기기의 현재 화면을 사용하며 페어링 포트와 연결 포트는 다릅니다.

| 단계 | 확인할 화면 | 필요한 값 |
|---|---|---|
| 최초 신뢰 등록 | ‘페어링 코드로 기기 페어링’ 창 | IP:페어링 포트와 6자리 코드 |
| 설치·재연결 | 무선 디버깅 첫 화면의 ‘IP 주소 및 포트’ | IP:연결 포트, 보통 코드 불필요 |

자동 검색은 `adb mdns services`로 확인합니다. 이 ADB 정보는 개발·APK 설치 때 사용하는 것으로, 앱을 실제로 쓸 때 매번 입력하는 정보가 아닙니다. 아래 Bluetooth 마우스 페어링 확인과도 별개의 절차입니다.

```powershell
adb pair WATCH_IP:PAIRING_PORT
adb connect WATCH_IP:CONNECT_PORT
adb -s WATCH_SERIAL install --no-streaming -r airmouse-wear-debug.apk
adb -s PHONE_SERIAL install --no-streaming -r airmouse-mobile-debug.apk
```

`-r` 업데이트는 설정을 유지합니다. 두 APK는 applicationId(`dev.galaxy.airmouse`)와 서명이 같아야 Data Layer가 동작합니다. CI/Cloud의 debug 인증서가 로컬 설치본과 다를 수 있으므로 서로 다른 빌드의 APK를 섞지 마세요. 업데이트 후 접근성 표시만 켜져 있고 서비스가 연결되지 않으면 Android 설정에서 직접 껐다 켜세요.

## 다른 기기에 앱 없이: Bluetooth 마우스와 Samsung Multi Control

1.3은 휴대전화의 공식 `BluetoothHidDevice`를 이용하는 선택 모드를 추가합니다. 실제 구성은 **워치 → 폰 앱 → Bluetooth HID 마우스 → Galaxy Book → Samsung Multi Control → 폰·탭**입니다. 이 경로에서는 PC 수신 EXE·탭 APK가 필요하지 않습니다. **Multi Control 기준 장치는 노트북으로 유지되며, 폰을 Samsung Multi Control의 기준 장치로 바꾸는 기능은 구현하지 않았습니다.**

1. 기존 노트북 → 폰·탭 Multi Control 연결을 유지합니다. 노트북이 켜져 있어야 합니다.
2. 폰 앱의 **Multi Control용 Bluetooth 마우스 → Bluetooth 권한 허용**을 누릅니다. 근처 기기 권한이 필요하며 알림 권한은 연결 중지 알림을 위해 요청합니다.
3. 목록에는 이미 페어링된 노트북/PC만 표시합니다. 노트북이 있으면 **마우스로 연결**을 누릅니다. 워치·이어폰·폰은 출력 대상으로 허용하지 않습니다.
4. 노트북이 없으면 **새 노트북 페어링 준비** → HID 등록 완료 후 **폰을 2분간 검색 가능하게 하기**를 누르고 시스템 허용을 승인합니다. Windows **설정 → Bluetooth 및 장치 → 장치 추가 → Bluetooth**에서 이 폰을 선택하고, 양쪽 시스템 화면의 확인 번호가 같으면 직접 승인합니다. 이 번호는 ADB 코드가 아니며 채팅이나 앱 입력란에 입력하지 않습니다. HID를 먼저 등록한 상태에서 페어링하므로 Windows가 마우스 서비스를 찾을 수 있습니다.
5. 워치에서 `Bluetooth · 연결됨`을 확인하고 이동합니다. 노트북에 마우스 입력을 보내므로 기본 커서가 움직여야 하며, Multi Control 화면 배치 방향으로 끝까지 이동해 다른 화면으로 넘어가는지 확인합니다.
6. 종료는 폰 앱의 **Bluetooth 마우스 중지** 또는 연결 알림의 **중지**를 사용합니다. 입력 수신을 끄거나 워치가 연결 해제되면 누른 입력을 해제합니다.

Galaxy Book에서 Bluetooth 마우스 드라이버 정상 상태를 확인했고, 사용자가 **북·탭·폰 모두 커서·클릭·스크롤이 동작함**을 확인했습니다. 이를 모든 앱의 핀치·탐색 단축키 호환성으로 확대하지 않습니다. 잘못된 기기에 연결하지 않도록 PC 장치 종류를 검사합니다. 이는 삼성 비공개 프로토콜을 호출하는 구현이 아니라 정상 Bluetooth 마우스 입력을 노트북의 기존 Multi Control에 제공하는 경로입니다. [Samsung Multi Control 안내](https://www.samsung.com/us/support/answer/ANS10001485/) · [Android HID API](https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice)

이 모드는 등록 중 폰의 기존 Bluetooth 키보드·마우스 수신 역할을 중지할 수 있습니다. 시스템이 HID 등록을 지원하지 않거나 다른 HID 앱이 점유하면 오류를 표시합니다. 포그라운드 연결 알림을 사용하며 서비스 종료 시 키·버튼을 놓고 등록과 연결을 해제합니다. 정상 프로필 API를 사용하고 시스템 권한을 우회하지 않습니다. 커서 모양은 노트북/Multi Control의 기본 포인터 설정을 따릅니다.

Bluetooth 경로의 핀치는 Ctrl+휠, 뒤로는 Alt+Left, 최근 앱은 Win+Tab으로 전송합니다. Multi Control이 다른 Android 화면에 단축키를 전달하는 방식은 삼성 구현과 대상 앱에 따라 다를 수 있습니다. 폰의 로컬 접근성 모드에서는 기존 두 점 터치·Android 전역 동작을 그대로 사용합니다. 상세 제약과 검증은 [HID와 Multi Control](docs/HID_MULTICONTROL.md)을 참고하세요.

## 수신 앱을 사용하는 대체 경로: Windows PC

1. PC와 휴대전화를 같은 Wi-Fi/LAN에 연결합니다.
2. `GalaxyWatchTouchpadReceiver.exe`를 실행하고 **수신 시작**을 누릅니다. 관리자 권한·자동 시작 등록은 필요하지 않습니다.
3. Windows 방화벽이 묻는 경우 사용하는 개인 네트워크에서만 허용합니다. 수신기는 TCP 40678을 사용합니다. 공유기의 AP 격리·게스트 Wi-Fi에서는 연결되지 않을 수 있습니다.
4. 수신기에서 휴대전화와 같은 네트워크의 IPv4 주소를 선택하고 **연결키 복사**를 누릅니다.
5. 휴대전화 Air Mouse → **연결 기기**에 기기 이름과 `am1://…` 연결키를 붙여넣고 **기기 등록**을 누릅니다.
6. 휴대전화에서 등록한 PC를 선택하고 ‘연결됨’을 기다립니다. 휴대전화 커서는 숨겨지고 PC의 기본 마우스 포인터가 움직입니다.
7. 수신 중지 또는 창 닫기로 PC 제어를 끝냅니다.

Windows 확대는 Ctrl+휠을 처리하는 브라우저·앱에서 동작합니다. 모든 앱의 네이티브 터치패드 핀치를 에뮬레이션하지는 않습니다. 아래 가장자리 위로 밀고 홀드는 Windows 작업 보기에 대응합니다. EXE의 SendInput은 관리자 권한 창·UAC·잠금 화면의 보안 제한을 우회하지 않습니다. EXE는 상용 코드 서명 인증서로 서명하지 않은 개발 빌드입니다.

## 수신 앱을 사용하는 대체 경로: 갤럭시탭

1. 탭에도 `airmouse-mobile-debug.apk`를 설치합니다. 워치와 직접 페어링할 필요는 없습니다.
2. 탭에서 접근성 서비스를 직접 켜고 **입력 수신**, **이 기기를 수신기로 사용**을 켭니다.
3. 탭의 ‘연결키 복사’ 값을 휴대전화의 **연결 기기**에 등록합니다.
4. 휴대전화에서 해당 탭을 선택합니다. 잠금이 풀린 탭에 커서가 표시됩니다.
5. 탭의 수신 모드를 끄거나 접근성을 중지하면 연결과 커서가 해제됩니다.

휴대전화가 중계기이므로 휴대전화와 워치는 계속 페어링되어 있어야 합니다. PC·탭을 선택한 동안에는 중계 휴대전화의 화면을 꺼도 전달하도록 설계했습니다. 수신 탭은 자체 잠금 상태를 검사합니다. Wi-Fi 절전·백그라운드 종료 등에 따른 실기기 장시간 유지 동작은 추가 확인이 필요합니다.

이 수신 앱 경로의 기기 전환은 **직접 선택 방식**입니다. 자체 화면 가장자리 자동 전환, 동시 커서 미러링, 키보드·클립보드·파일 공유는 구현하지 않았습니다. PC와 탭에는 각각 수신 프로그램이 필요합니다. 연결이 끊긴 대상의 입력을 휴대전화로 자동 우회하지 않습니다. 앱을 추가 설치하지 않으려면 위 Bluetooth/Multi Control 경로를 확인하세요.

## 연결과 개인정보

워치 → 휴대전화는 Wear OS MessageClient를 사용합니다. Bluetooth 마우스 모드는 OS가 페어링한 노트북에 HID 입력을 보내며, 수신 앱 모드는 등록한 PC·탭에 로컬 TCP로 전송합니다. 외부 중계·분석 서버를 두지 않습니다. 화면 내용·입력 내역을 읽거나 저장하지 않습니다. LAN 연결키는 임의 생성한 256비트 비밀키이며, 접속마다 새 난수와 HKDF-SHA256으로 방향별 키를 만들고 AES-256-GCM으로 고정 크기 입력을 인증·암호화합니다. 연결키를 아는 기기에는 조작 권한이 있으므로 공유하지 마세요. 키는 앱 전용 설정에 저장하며 Android 백업은 비활성화했습니다. Windows 키는 현재 사용자 LocalAppData에 저장합니다.

이동은 종류별 최신 프레임으로 합산하고 클릭은 제한된 별도 큐와 ACK를 사용합니다. 연결이 끊기면 대기 입력을 폐기하며, 이전 세션·순서 역전·250 ms 이상 오래된 입력을 거부합니다. 센서·관성 적분·무한 이동 큐를 사용하지 않습니다.

## 빌드와 테스트

JDK 25, Android SDK Platform 37.2, Build Tools 36.0.0을 설치하고 `local.properties`에 로컬 SDK 경로를 지정합니다. 저장소의 Gradle Wrapper를 사용합니다.

```powershell
.\gradlew.bat :core:test :link:testDebugUnitTest :mobile:testDebugUnitTest :mobile:assembleDebug :wear:assembleDebug :wear:assembleDebugAndroidTest :mobile:lintDebug :wear:lintDebug --console=plain
```

Linux/macOS에서는 `./gradlew`를 사용합니다. `targetSdk=36`이므로 현재 로컬 네트워크는 INTERNET 권한을 사용합니다. 향후 target 37 이상으로 올리면 [Android 로컬 네트워크 권한](https://developer.android.com/privacy-and-security/local-network-permission) 처리를 추가해야 합니다.

Windows 수신기 개발·패키징:

```powershell
python -m pip install -r desktop/requirements.txt
python -m unittest discover -s desktop -v
python desktop/receiver.py
.\desktop\build.ps1
```

사용자가 접근성 서비스를 켠 USB 폰에서 실제 드래그를 확인하려면 debug APK 설치 후 아래 검사를 사용합니다. 다른 앱 대신 비어 있는 진단 화면에만 터치를 보냅니다. 진단 Activity는 debug 빌드에만 포함하고 Android의 DUMP 권한으로 보호하며 release APK에는 포함하지 않습니다. 폰과 같은 프로세스에 접근성 서비스가 있어 instrumentation으로 앱을 종료하는 방식 대신 실행 중 서비스를 사용합니다.

```powershell
python tools/verify_accessibility_drag.py --adb PATH_TO_ADB --phone PHONE_SERIAL
python tools/verify_accessibility_drag.py --adb PATH_TO_ADB --phone PHONE_SERIAL --watch WATCH_SERIAL --watch-only
```

첫 명령은 정지 유지·픽셀 미만 이동·이동 없이 해제·전송 중 빠른 해제를 검사합니다. 두 번째는 워치 화면의 터치를 재현해 실제 Data Layer와 폰 접근성 서비스를 통과한 DOWN/MOVE/UP을 검사합니다. 검사 중에는 실제 기기의 화면을 만지지 않고, 완료 후 일반 Air Mouse 앱으로 돌아갑니다.

프로젝트는 `core`(프로토콜·가속·경계·암호화·HID 보고서), `link`(Data Layer·LAN 연결), `wear`(터치 제스처·UI), `mobile`(중계·수신·접근성 커서·Bluetooth HID·설정), `desktop`(Windows 수신기)로 나뉩니다. Gradle·Python 라이브러리 버전은 저장소 설정에 고정되어 있습니다.

## 검증과 제한

[검증 결과](docs/VALIDATION.md) · [설계](docs/ARCHITECTURE.md) · [실기기 점검표](docs/DEVICE_TEST_PLAN.md)

Android는 접근성 오버레이와 터치 제스처를 사용하는 가상 커서입니다. HID 마우스·호버·일반 우클릭·보호 화면 조작을 제공하지 않습니다. 스크롤·핀치는 커서가 가리키는 콘텐츠의 지원 여부에 따르며, 가장자리에서는 핀치 두 점이 화면 안에 들어오도록 중심을 이동합니다. Android 최근 앱·홈·뒤로는 [AccessibilityService의 공식 전역 동작](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)으로 실행합니다. 실제 손가락 터치·다른 서비스가 제스처를 취소할 수 있습니다. Windows는 [SendInput](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-sendinput)을 사용하고 시스템 보안 정책을 따릅니다.
