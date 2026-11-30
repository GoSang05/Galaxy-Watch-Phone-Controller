# Air Mouse 1.2 검증 결과

2026-11-30 KST, Windows 로컬 작업 환경에서 수행했다. 빌드 성공, 자동 테스트, 실사용 제스처를 구분한다.

## 환경 및 빌드

- JDK 25.0.4, 저장소 Gradle Wrapper 9.6.0, Android SDK Platform 37.2, Build Tools 36.0.0.
- `mobile` 및 `wear` debug APK 1.2.0 / versionCode 3 빌드 성공.
- 두 APK의 apksigner 검증 성공, 인증서 SHA-256 일치. 기존 로컬 서명을 사용해 설정을 유지하며 업데이트했다.
- `:core:test :link:testDebugUnitTest :mobile:assembleDebug :wear:assembleDebug :wear:assembleDebugAndroidTest :mobile:lintDebug :wear:lintDebug`: BUILD SUCCESSFUL.
- Lint: mobile 오류 0·경고 12, wear 오류 0·경고 4. 경고가 없는 빌드라고 주장하지 않는다.
- Windows x64 EXE: Python 3.14.3, cryptography 49.0.0, PyInstaller 6.22.3으로 생성 성공.

## 자동 테스트: 고유 44개 통과

| 구분 | 결과 | 확인 범위 |
|---|---|---|
| core JVM | 16/16, 실패·건너뜀 0 | 패킷/lease/재전송, 가속의 속도·샘플링 특성, 화면 경계·핀치 좌표, 키 파싱, 암호화 왕복·잘못된 키 거부 |
| link JVM | 3/3, 실패·건너뜀 0 | 실제 루프백 TCP 중계·수신, 이동 합산·명령 ACK, 연결 해제, 잠금 상태 변경·복구, 잘못된 키 |
| Windows Python | 10/10 | 입력 구조체, 소수 이동, 2축 휠·줌 방향·탐색 단축키, TCP·오래된 입력·중복·인증·변조·잠금 검사 |
| Wear UI | 15/15 | 버튼 없는 전체 화면, 이동·탭·더블탭·길게 누르기, 더블탭 홀드, 두 손가락 상하·좌우·대각선, 핀치 양방향, 접촉 해제·모드 전환·세 손가락 최근 앱·미연결 입력 무시 |

최종 Wear UI 15개는 Wear OS API 36 에뮬레이터(213dp 원형 화면, 20.209초)와 실제 Galaxy Watch8 SM-L325N/API 37(438×438 / 340dpi, 23.091초)에서 각각 모두 통과했다. 최종 로그는 전달 폴더의 `reports/v1.2.0/`에 보관한다. UI 테스트는 콜백을 기록하는 화면으로 실행하며 실제 휴대전화에 터치/스크롤을 보내지 않는다. 같은 테스트의 재실행을 고유 테스트 수에 중복 합산하지 않는다.

추가 검사:

- 실제 Kotlin/JVM LanSecure → Windows/Python 수신부 사이에서 서로 다른 단조 시계를 동기화하고 10종 입력을 인증·암호화해 전송, 모든 ACK 확인. OS 입력 대신 기록용 수신기를 사용했다.
- Windows 소스 UI 초기화와 패키징 EXE `--smoke-test` 실행 성공(종료 코드 0).
- Windows 입력 데스크톱 준비 상태 확인, 실제 SendInput 0픽셀 이동 호출 성공. 키·클릭·휠을 사용자 앱에 주입하지 않았다.
- 원형 화면 배치를 확인한 뒤 사용자 요청에 따라 워치 메뉴·하단 버튼을 제거했다.

## 실제 기기 설치

- Galaxy S24 SM-S921N/API 37: APK 교체 설치 Success, 앱 실행 성공.
- Galaxy Watch8 SM-L325N/API 37: APK 교체 설치 Success, 실기기 UI 테스트 통과 후 앱 실행 성공.
- 휴대전화의 기존 접근성 동의 활성 상태와 실행 중인 AirMouseService 바인딩 확인. 접근성 동의를 자동 활성화하지 않았다.

## 아직 검증하지 않은 범위

사용자는 실제 콘텐츠에서 추가한 기능이 동작한다고 확인했다. 이후 요청에 따라 워치 메뉴를 제거하고 최근 앱 요청을 세 손가락 위로 밀기로 바꿨다. 변경된 최근 앱 제스처의 One UI 실사용과 체감 가속은 추가 확인이 필요하다. 실기기 UI 테스트 통과를 모든 앱에 대한 접근성 제스처 성공으로 간주하지 않는다.

갤럭시탭에는 아직 설치하지 않았다. Windows 수신 EXE의 생성·실행·프로토콜은 확인했지만, 실제 휴대전화에서 PC를 등록해 사용자 앱을 조작하는 전체 경로와 PC/탭 간 전환은 확인하지 않았다. 무선 지연 상한·장시간 배터리·절전·라우터 격리·IP 변경·모든 Windows 앱의 Ctrl+휠 호환성은 측정하지 않았다. 물리적 화면 가장자리 자동 전환과 삼성 Multi Control 호환은 구현하지 않았다.

재현 방법과 수동 점검 항목은 [README](../README.md)와 [실기기 점검표](DEVICE_TEST_PLAN.md)를 참고한다. 전달 폴더의 `reports/v1.2.0/`에는 빌드·테스트 로그를 별도로 보관한다.
