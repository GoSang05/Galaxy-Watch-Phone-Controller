# Air Mouse 1.3 검증 결과

2026-11-30 KST, Windows 로컬 작업 환경에서 수행했다. 빌드·자동 테스트·Bluetooth 등록·올바른 PC 연결·Multi Control 동작을 각각 구분한다.

## 빌드

- JDK 25.0.4, Gradle Wrapper 9.6.0, Android SDK Platform 37.2, Build Tools 36.0.0.
- mobile / wear debug APK: 1.3.0, versionCode 4. 두 APK 빌드 성공.
- core·link·mobile 단위 테스트, mobile/wear Lint, wear UI 테스트 APK 빌드 성공.
- Lint: mobile 오류 0·경고 12, wear 오류 0·경고 4.
- Windows 수신기: Python 3.14.3 / cryptography 49.0.0 / PyInstaller 6.22.3으로 EXE 생성 성공. Bluetooth 경로에서는 이 EXE가 필요하지 않다.

## 고유 자동 테스트 60개 통과

| 구분 | 결과 | 확인 범위 |
|---|---|---|
| core JVM | 23/23 | 프로토콜·오래된 입력·세션·순번, 가속의 속도·샘플링 특성, 화면 경계와 핀치 좌표, LAN 인증·암호화, HID descriptor 크기·signed 좌표·클릭·스크롤·modifier 해제 |
| link JVM | 4/4 | 실제 루프백 TCP, 입력 합산·ACK, 잠금/연결 복구, 잘못된 키, 탐색 명령 전 이동 폐기 |
| mobile JVM | 5/5 | PC 대상 검사, 더블클릭 간격·취소·전송 실패·지연·만료 검사 |
| Windows Python | 10/10 | 네이티브 구조체·입력 매핑·소수 이동·단축키, 실제 TCP·만료·순번·잘못된 키·변조·잠금 |
| Watch UI | 18/18 | 버튼 없는 전체 화면, 이동·탭·더블탭·길게 누르기, 더블탭 홀드, 두 손가락 상하/좌우/대각선·핀치, 접촉 해제, 오른쪽 가장자리 뒤로, 아래 가장자리 홀드 최근 앱, 중앙 이동과 짧은 아래 스와이프의 탐색 방지 |

모두 실패·오류·건너뜀 0. Watch UI는 실제 Galaxy Watch8 SM-L325N/API 37, 438×438 / 340dpi에서 27.182초에 통과했다. UI 콜백을 기록하는 테스트이므로 실제 폰에 클릭·터치를 보내지 않는다. 이 버전은 실기기를 사용했으며 에뮬레이터에서 추가 실행하지 않았다. 이전 버전의 재실행을 중복 합산하지 않았다.

## 실제 기기 및 사용자 확인

- Watch8: 1.3 APK 교체 설치·UI 테스트·앱 실행 성공. 세 손가락 대신 한 손가락 가장자리 탐색을 구현했다.
- Galaxy S24 SM-S921N/API 37: 1.3 APK 교체 설치·앱 실행·접근성 서비스 동작을 확인했다. 기존 로컬 인증서로 설정을 유지했다.
- 사용자가 Bluetooth 모드를 중지한 뒤 폰의 기존 커서 이동이 정상으로 돌아온다고 확인했다. 기본 커서 알고리즘을 바꾸지 않고 Bluetooth 대상 선택 문제를 분리했다.
- 근처 기기·알림 권한은 사용자가 앱에서 허용했다. ADB로 런타임 권한이나 접근성 동의를 자동 허용하지 않았다.
- S24의 HID_DEVICE 프로필과 실제 HID 등록 성공을 확인했다. 초기 연결됨 표시는 PC가 아닌 대상으로 연결됐을 가능성이 있어 **Windows 노트북 연결 성공으로 계산하지 않았다.**
- PC만 선택하고 연결 시점에도 PC 종류를 검증하도록 수정했다. 새 노트북은 HID 등록 후 표준 검색 가능 확인 → Windows Bluetooth 장치 추가로 페어링하도록 했다. 워치를 출력 대상으로 다시 고를 수 없다.
- 이후 Galaxy Book에서 Bluetooth 버스의 HID 마우스 드라이버가 정상 상태로 생성된 것을 확인했다. 사용자가 워치로 **북·탭·폰 모두 제어되고 클릭·스크롤도 동작한다**고 확인했다. PC 수신 EXE나 탭 APK를 추가 설치하는 경로가 아니라 기존 Multi Control을 사용하는 Bluetooth 경로다.
- 사용자가 HID 더블클릭만 동작하지 않는다고 보고했다. 간격 없이 보내던 네 보고서를 0/35/125/160ms로 분리하고, 완료 전 다른 움직임이 섞이지 않도록 수정했다. 이 수정은 단위 테스트·APK 빌드·Lint를 통과했으며 별도 실사용 확인 대상이다.

## 남은 실사용 검증

- 더블클릭 시간 간격 수정본 설치 후 실제 파일/버튼에서 두 번 클릭 처리 확인.
- HID의 Ctrl+휠·Alt+Left·Win+Tab이 Multi Control의 다른 Android 화면에서 어떻게 처리되는지 확인.
- 최종 가장자리 제스처가 One UI에서 실제 뒤로/최근 앱을 실행하는지 사용자 확인.
- 장시간 배터리·절전·Bluetooth 재연결·Wi-Fi IP 변경·동시 실제 키보드 조작 영향.

폰을 Samsung Multi Control의 기준 장치로 바꾸는 공개 연동을 구현했다고 주장하지 않는다. 새 경로에서도 노트북이 기준 장치이며, Bluetooth 연결·등록 콜백 성공과 Multi Control 전체 경로 성공은 다르다. 상세 구성은 [HID와 Multi Control](HID_MULTICONTROL.md), 설치는 [README](../README.md)를 참고한다.
