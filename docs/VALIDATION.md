# Air Mouse 1.3.2 검증 결과

2026-11-30 KST, Windows 로컬 작업 환경에서 수행했다. 빌드·자동 테스트·Bluetooth 등록·올바른 PC 연결·Multi Control 동작을 각각 구분한다.

## 빌드

- JDK 25.0.4, Gradle Wrapper 9.6.0, Android SDK Platform 37.2, Build Tools 36.0.0.
- mobile debug APK: 1.3.2, versionCode 6. 변경 없는 wear debug APK: 1.3.1, versionCode 5. 모두 빌드 성공. 최신 전체 검사 로그는 `BUILD SUCCESSFUL in 1m 59s`이며 mobile release APK 빌드도 포함한다.
- core·link·mobile 단위 테스트, mobile/wear Lint, wear UI 테스트 APK 빌드 성공.
- Lint: mobile 오류 0·경고 12, wear 오류 0·경고 4.
- Windows 수신기: Python 3.14.3 / cryptography 49.0.0 / PyInstaller 6.22.3으로 EXE 생성 성공. Bluetooth 경로에서는 이 EXE가 필요하지 않다.
- APK manifest 검사로 debug에 진단 Activity가 있고 release에는 없는 것을 확인했다. release APK는 서명하지 않은 빌드 검사물이며 폰에 설치한 파일은 기존 로컬 인증서의 debug APK다.

## 고유 자동 테스트 75개 통과

| 구분 | 결과 | 확인 범위 |
|---|---|---|
| core JVM | 29/29 | 프로토콜·오래된 입력·세션·순번, 가속의 속도·샘플링 특성, 화면 경계와 핀치 좌표, LAN 인증·암호화, HID 버튼 유지·해제, 명령 경계의 이동 순서·송신 중 합산·80ms 만료·큐 상한 |
| link JVM | 4/4 | 실제 루프백 TCP, 입력 합산·ACK, 잠금/연결 복구, 잘못된 키, 탐색 명령 전 이동 폐기 |
| mobile JVM | 5/5 | PC 대상 검사, 더블클릭 간격·취소·전송 실패·지연·만료 검사 |
| Windows Python | 10/10 | 네이티브 구조체·입력 매핑·소수 이동·단축키, 실제 TCP·만료·순번·잘못된 키·변조·잠금 |
| Watch UI | 22/22 | 버튼 없는 전체 화면, 이동·탭·더블탭·길게 누르기, 더블탭 후 수직/수평 드래그, 정지 중 누름 유지·비활성화 시 해제·두 손가락 전환 전 해제, 2dp 이동 반응, 두 손가락 pan/핀치, 가장자리 탐색 |
| S24 실제 터치 | 4/4 | 정지 중 DOWN 유지 후 이동·해제, 픽셀 미만 변화, 움직임 없이 유지·해제, 최초 터치 전송 중 빠른 이동·해제. 모두 DOWN 1회 / UP 1회 / CANCEL 0회 / 오류 0회 |
| Watch → S24 통합 | 1/1 | 실제 워치 앱의 더블탭 홀드 이동 → MessageClient → 폰 접근성 터치. DOWN 1회 / MOVE 7회 / UP 1회 / CANCEL 0회, 155px 이상 이동 |

최종 실행은 모두 실패·오류·건너뜀 0. Watch UI는 실제 Galaxy Watch8 SM-L325N/API 37, 438×438 / 340dpi에서 29.119초에 통과했다. 첫 실행에서는 테스트 Activity의 Compose 계층 소실로 1건 실패했고, 테스트 Activity에도 화면 유지 플래그를 설정한 뒤 전체 22개를 재실행해 통과했다. UI 콜백을 기록하는 테스트이므로 실제 폰에 클릭·터치를 보내지 않는다. 이 버전은 실기기를 사용했으며 에뮬레이터에서 추가 실행하지 않았다. 이전 실행을 중복 합산하지 않았다.

1.3.2에서는 변경된 폰의 빌드·JVM/Lint 검사와 S24 실제 터치 4개, 워치→폰 통합 1개를 실행했다. 변경 없는 워치 UI 22개와 Windows 10개는 앞서 검증한 결과를 유지하며 이번에 다시 실행하지 않았다. 최초 폰 instrumentation 시도는 동일 앱 프로세스의 접근성 서비스에 연결하지 못해 가정 조건으로 종료했으므로 통과 수에 포함하지 않는다. 이후 해당 테스트는 연결 실패를 건너뛰지 않고 실패로 표시하도록 바꾸고, 실제 기기 회귀는 실행 중 서비스를 사용하는 shell 전용 debug 진단 Activity와 Python 검사로 수행했다. 진단은 자체 빈 창만 사용하고 접근성 동의를 변경하지 않는다.

## 실제 기기 및 사용자 확인

- Watch8: 1.3 APK 교체 설치·UI 테스트·앱 실행 성공. 세 손가락 대신 한 손가락 가장자리 탐색을 구현했다.
- Galaxy S24 SM-S921N/API 37: 1.3 APK 교체 설치·앱 실행·접근성 서비스 동작을 확인했다. 기존 로컬 인증서로 설정을 유지했다.
- 사용자가 Bluetooth 모드를 중지한 뒤 폰의 기존 커서 이동이 정상으로 돌아온다고 확인했다. 기본 커서 알고리즘을 바꾸지 않고 Bluetooth 대상 선택 문제를 분리했다.
- 근처 기기·알림 권한은 사용자가 앱에서 허용했다. ADB로 런타임 권한이나 접근성 동의를 자동 허용하지 않았다.
- S24의 HID_DEVICE 프로필과 실제 HID 등록 성공을 확인했다. 초기 연결됨 표시는 PC가 아닌 대상으로 연결됐을 가능성이 있어 **Windows 노트북 연결 성공으로 계산하지 않았다.**
- PC만 선택하고 연결 시점에도 PC 종류를 검증하도록 수정했다. 새 노트북은 HID 등록 후 표준 검색 가능 확인 → Windows Bluetooth 장치 추가로 페어링하도록 했다. 워치를 출력 대상으로 다시 고를 수 없다.
- 이후 Galaxy Book에서 Bluetooth 버스의 HID 마우스 드라이버가 정상 상태로 생성된 것을 확인했다. 사용자가 워치로 **북·탭·폰 모두 제어되고 클릭·스크롤도 동작한다**고 확인했다. PC 수신 EXE나 탭 APK를 추가 설치하는 경로가 아니라 기존 Multi Control을 사용하는 Bluetooth 경로다.
- 사용자가 HID 더블클릭만 동작하지 않는다고 보고했다. 간격 없이 보내던 네 보고서를 0/35/125/160ms로 분리하고, 완료 전 다른 움직임이 섞이지 않도록 수정했다. 이 수정은 단위 테스트·APK 빌드·Lint를 통과했으며 별도 실사용 확인 대상이다.
- 추가 확인에서 ‘더블탭 후 하단 바를 잡아 올리기’가 필요함을 확인했다. 기존 동작은 휠 스크롤이라 버튼이 눌리지 않았다. 1.3.1에서 실제 DRAG_START → MOVE → DRAG_END로 변경하고 정지·해제·취소·두 손가락 전환을 검증했다.
- Watch8은 1.3.1 교체 설치·22개 UI 테스트·앱 재실행에 성공했다. 이후 S24도 USB ADB로 1.3.1(versionCode 5)을 교체 설치했고, 설치된 APK의 SHA-256 일치·앱 실행·접근성 서비스의 프로세스 연결을 확인했다. 업데이트로 중지된 HID 출력은 기존 노트북에 다시 연결해야 한다. Multi Control을 통한 실제 하단 바 드래그는 아직 확인하지 않았다.
- 전송 대기 20→10ms, 중앙 이동 문턱 2dp, 전송 중 프레임 폐기 대신 최신 80ms 합산, 중간 속도 가속 조정을 적용했다. 전체 경로의 실제 지연이나 체감 개선을 측정했다고 주장하지 않는다.
- 사용자가 로컬 폰에서도 드래그가 안 된다고 보고했다. 기존 엔진을 S24 자체 진단 창에서 실행하자 DOWN 직후 취소되고 UP 없이 끝나는 것을 재현했다. 움직임 없는 연속 stroke가 빈 MotionEvent 목록이 되어 실패하는 동작과 일치했다. [Android 입력 구현](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/accessibility/java/com/android/server/accessibility/MotionEventInjector.java)
- 1.3.2는 정지 중 추가 stroke를 보내지 않고 기존 willContinue 포인터를 유지한다. 이동과 해제만 이어 보내며 좌표는 Android와 같은 화면 픽셀로 비교한다. 30초 안전 해제는 별도 타이머로 유지한다. 실제 S24의 4개 회귀 및 워치→폰 전체 경로에서 연속 터치를 확인했다.
- S24에 USB로 1.3.2를 교체 설치한 뒤 versionCode 6·APK SHA-256 일치·접근성 서비스 연결을 확인했다. 진단 완료 후 폰·워치를 일반 Air Mouse 화면으로 복귀시켰다. Bluetooth 출력은 사용자가 확인 중이던 로컬 폰 모드로 유지했다.

## 남은 실사용 검증

- 설치된 1.3.1에서 기존 노트북 HID 출력을 재연결한 뒤 실제 파일/버튼에서 두 번 클릭 처리 확인.
- Bluetooth 연결 상태에서 커서를 폰/탭으로 옮겨 하단 바를 잡고 위로 움직인 뒤 홀드했을 때 One UI 최근 앱이 뜨는지 확인. 네이티브 마우스 드래그를 One UI/Multi Control이 처리하는 범위에 의존한다.
- 느린 정밀 이동·중간 속도·빠른 이동의 체감과 멈춤 후 잔여 움직임 여부 확인.
- HID의 Ctrl+휠·Alt+Left·Win+Tab이 Multi Control의 다른 Android 화면에서 어떻게 처리되는지 확인.
- 최종 가장자리 제스처가 One UI에서 실제 뒤로/최근 앱을 실행하는지 사용자 확인.
- 장시간 배터리·절전·Bluetooth 재연결·Wi-Fi IP 변경·동시 실제 키보드 조작 영향.

폰을 Samsung Multi Control의 기준 장치로 바꾸는 공개 연동을 구현했다고 주장하지 않는다. 새 경로에서도 노트북이 기준 장치이며, Bluetooth 연결·등록 콜백 성공과 Multi Control 전체 경로 성공은 다르다. 상세 구성은 [HID와 Multi Control](HID_MULTICONTROL.md), 설치는 [README](../README.md)를 참고한다.
