# 폰을 입력원으로 사용하는 Bluetooth 경로

사용자 목표는 폰·워치 앱만 설치하고 기존 Galaxy Book·탭 Multi Control 연결로 커서를 공유하는 것이다. 기존 접근성 오버레이는 폰 안의 가상 커서라서 삼성 Multi Control의 마우스 입력원이 아니다. 1.3에는 폰이 정식 Bluetooth HID 마우스가 되는 별도 출력을 추가했다.

```mermaid
flowchart LR
  W[Watch8 터치패드] -->|MessageClient| P[폰 앱]
  P -->|공식 Bluetooth HID| B[Galaxy Book 기본 마우스]
  B -->|기존 Samsung Multi Control| T[Galaxy Tab]
  B -->|기존 Samsung Multi Control| F[Galaxy Phone]
```

입력의 출발점은 워치·폰이며 **Multi Control의 기준 장치는 계속 노트북**이다. 폰을 Multi Control 기준 장치로 승격하거나 삼성 전용 프로토콜을 구현한 것이 아니다. 이 경로가 정상 동작하면 다른 기기에 우리 앱을 설치할 필요는 없다. 기준 노트북은 켜져 있고 기존 Multi Control 연결이 유지되어야 한다.

## 연결

1. 기존 노트북 → 폰·탭 Multi Control 연결을 유지한다.
2. 폰의 Air Mouse 접근성 서비스와 입력 수신을 켠다. 현재 Watch MessageClient 수신 수명주기는 이 서비스가 소유한다.
3. `Multi Control용 Bluetooth 마우스` 카드에서 근처 기기 권한을 허용한다. 알림 권한은 연결 중지 알림을 위한 것이며 거부해도 Bluetooth 권한이 있으면 연결 시도를 할 수 있다.
4. 이미 페어링된 PC가 목록에 있으면 선택한다. 없으면 `새 노트북 페어링 준비` → `폰을 2분간 검색 가능하게 하기` → 시스템 허용을 누른다. Windows Bluetooth 장치 추가에서 이 폰을 고르고 두 기기 화면의 확인 번호를 직접 확인한다. HID를 등록한 뒤 페어링해야 Windows가 마우스 서비스를 발견할 수 있다.
5. 워치의 연결 표시가 Bluetooth로 바뀌면 노트북 기본 커서 이동을 확인한다. 기존 Multi Control 배치의 화면 가장자리까지 이동해 탭·폰으로 넘어가는지 확인한다.
6. 폰 앱 또는 알림에서 연결을 중지하면 등록·연결과 누른 키를 해제한다. 로컬 가상 커서·LAN 출력으로 돌아갈 수 있다.

Bluetooth 페어링 또는 런타임 권한은 ADB로 자동 허용하지 않는다. 앱은 사용자의 버튼 동작으로만 `connectedDevice` 포그라운드 서비스를 시작하며, 부팅 자동 시작·발견 가능 상태 강제 전환·페어링 우회·삼성 비공개 API를 사용하지 않는다. 새 PC 페어링에만 BLUETOOTH_ADVERTISE와 표준 ACTION_REQUEST_DISCOVERABLE 시스템 확인을 사용한다. 이미 다른 앱이 HID를 등록했다면 실패를 표시한다.

## 구현

- `HidMouseService`: BluetoothProfile.HID_DEVICE 프록시, registerApp 콜백, 연결과 재연결, 권한 취소, get/set report, foreground 알림, 종료 정리.
- `HidHostPolicy`: Bluetooth Computer 종류만 허용하고 워치·폰·이어폰·알 수 없는 종류를 차단한다. 워치 입력을 같은 워치로 다시 보내는 연결을 막는다. 새 페어링에서는 연결된 PC를 확인한 뒤 출력 대상을 확정한다.
- `HidReports`: HID 규격의 상대 마우스와 키보드 보고서. Report 1은 버튼 5개 + signed 16bit X/Y + signed 8bit 수직 휠/AC Pan(7바이트), Report 2는 modifier/reserved/6-key 키보드(8바이트)다. 입력 문자열·비밀번호를 읽거나 기록하지 않는다.
- 커서·클릭·두 축 휠·Ctrl+휠 줌·Win+Tab·Alt+Left를 전송한다. 키보드는 이 단축키만 사용한다. modifier는 각 명령 직후 해제하고, STOP·연결 종료·서비스 종료에도 중립 보고서를 보낸다.
- HID 더블클릭은 0/35/125/160ms에 누름/뗌/누름/뗌을 보낸다. 다음 간격은 실제 이전 전송 시점부터 측정해 메인 스레드가 지연되어도 네 보고서를 한 번에 몰아 보내지 않는다. 완료 전 이동/스크롤 보고서는 섞지 않아 클릭 위치를 유지한다. 250ms를 넘긴 시퀀스는 취소·해제하고, 짧은 partial wake lock은 완료·취소 시 놓으며 최대 500ms로 제한한다.
- 연결 전에는 입력을 보내지 않는다. 워치 세션 만료 시 누른 입력을 해제하고, 기기 전환 중 쌓인 이전 이동은 재생하지 않는다. HID 서비스가 실행 중인 채 노트북 연결만 끊어지면 폰 가상 커서로 우회하지 않는다. HID 서비스를 중지·등록 해제해 실행 상태가 종료되면 선택된 로컬/LAN 경로로 돌아간다. 이때 Multi Control 포인터가 폰에 남아 있으면 가상 커서와 두 개가 보일 수 있다. 같은 Multi Control 커서를 계속 움직이려면 폰→북 Bluetooth HID 입력 연결을 유지해야 한다.
- HID 활성 시 폰 오버레이를 숨긴다. 커서 표시·모양·다른 화면으로의 이동은 노트북과 Samsung Multi Control이 담당한다.
- 1.3.1은 더블탭 후 두 번째 접촉을 유지하고 움직이면 실제 왼쪽 버튼 드래그를 보낸다. 모든 이동 보고서에 버튼 1이 유지되며, 정지 중에도 해제하지 않는다. 손을 떼거나 취소·두 손가락 전환 시 중립 보고서를 보낸다. 비정상 장시간 누름은 30초 제한으로 해제한다. 휠 스크롤은 두 손가락으로 실행한다. 이로써 하단 바를 잡고 위로 끄는 데 필요한 입력을 제공하지만, Multi Control/One UI의 시스템 탐색 지원은 실기기에서 별도로 확인한다.

## 제한과 검증 구분

삼성 공식 안내는 Galaxy Book 등의 연결된 마우스·키보드 공유를 설명한다. 공개 문서 조사에서 서드파티 앱이 폰을 Multi Control 기준 장치로 지정하는 API는 찾지 못했다. 이 판단을 모든 삼성 내부 API가 존재하지 않는다는 주장으로 확장하지 않는다.

S24의 등록과 Galaxy Book의 Bluetooth 마우스 드라이버 정상 상태를 확인했고, 사용자가 워치로 북·탭·폰의 커서/클릭/스크롤이 동작한다고 확인했다. 이를 모든 앱의 핀치·탐색·단축키 호환성으로 확대하지 않는다. HID 더블클릭 시간 간격 수정은 별도 검증한다. 실제 상태는 [검증 결과](VALIDATION.md)에 기록한다.

키보드 단축키를 Multi Control이 다른 Android 화면으로 전달하는 방식과 Ctrl+휠 줌 지원은 앱별로 다를 수 있다. 폰의 로컬 모드에서 쓰는 dispatchGesture 핀치/Android 전역 동작과 동일하다고 보장하지 않는다. 등록 동안 폰의 Bluetooth HID Host 서비스가 중지될 수 있어 폰에 연결된 기존 Bluetooth 마우스·키보드에 영향을 줄 수 있다.

## 공식 자료

- [Samsung Multi Control](https://www.samsung.com/us/support/answer/ANS10001485/)
- [Android BluetoothHidDevice](https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice)
- [Android connectedDevice foreground service](https://developer.android.com/develop/background-work/services/fgs/service-types#connected-device)
- [USB-IF HID 규격과 Usage Tables](https://usb.org/hid)
