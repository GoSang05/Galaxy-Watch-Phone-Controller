# 전체 화면 터치패드·홀드 스크롤 검증

검증일: 2026-11-30 (Asia/Seoul).

워치 화면 전체를 터치패드로 바꾸고 오른쪽 스크롤바를 제거했습니다. 두 번 탭한 뒤 두 번째 터치를 누른 채 드래그하면 세로 스크롤을 보내고, 손을 떼면 다음 드래그는 커서 이동으로 돌아갑니다. 이동 없이 두 번 탭하고 떼면 기존 더블클릭을 보냅니다.

## 클라우드 빌드 검증

JDK 25.0.5.1, Gradle 9.6.0, Android SDK Platform 37.2, Build Tools 36.0.0으로 다음 명령을 실행했습니다.

```sh
bash gradlew :core:test :mobile:assembleDebug :wear:assembleDebug :mobile:lintDebug :wear:lintDebug :wear:assembleDebugAndroidTest --console=plain
```

- `core` 단위 테스트: 8개 통과, 실패·건너뜀 0개.
- 휴대전화·워치 debug APK 빌드: 통과.
- 휴대전화·워치 Lint: 오류 0개. 경고는 각각 10개·4개이며 기존 코드의 API/리소스 등의 경고가 남아 있습니다.
- 워치 UI 테스트 APK 컴파일·빌드: 통과. 이 결과만으로 UI 테스트 실행 통과를 의미하지 않습니다.
- `apksigner verify`: 두 APK 검증 통과, 두 앱의 서명 인증서 일치.
- SDK 확인·환경 활성화·빌드가 포함된 설치 스크립트 재실행: 통과. 두 번째 빌드는 캐시를 재사용했습니다.

## 기기 검증 범위

워치 UI 테스트는 콜백을 기록하는 테스트 화면을 사용하며 실제 휴대전화에 클릭/스크롤을 보내지 않습니다. 전체 화면 크기, 일반 드래그, 두 번째 탭 홀드 스크롤, 손을 뗀 뒤 이동 복귀, 가로 홀드 드래그, 단일/더블 탭·길게 누르기, 미연결 입력 무시를 검사합니다.

### UI 테스트 실행 제한

`ANDROID_SERIAL=emulator-5554 bash gradlew :wear:connectedDebugAndroidTest` 실행을 시도했으나 8개 테스트 중 완료된 항목은 0개입니다. 첫 실행은 Wear OS API 33 시스템의 `system_server`가 watchdog에 의해 종료되어 `INSTRUMENTATION_ABORTED: System has crashed`로 끝났습니다. 앱의 제스처 assertion 실패로 판단하지 않습니다.

이 클라우드에는 `/dev/kvm`이 없습니다. 강제 TCG 소프트웨어 모드에서는 부팅과 설치가 매우 느렸습니다. ADB의 전체 `getprop` 응답이 약 5.5초여서 기본 2초 제한에 걸리는 문제는 공식 ddmlib의 `-Dddmlib.getprop.timeout.sec=60` 설정으로 해결했습니다. 부팅 완료(`sys.boot_completed=1`), API 33, 패키지 서비스 응답까지 확인했으나 이후 APK 설치가 지연되어 실행을 중단했습니다. 가상 CPU 1개로도 다시 시도했으나 3분 내 부팅 완료를 확인하지 못했습니다. 시작한 에뮬레이터는 종료했습니다.

하드웨어 가속이 가능한 Wear OS 에뮬레이터 또는 테스트용 워치에서 UI 테스트를 실행해야 합니다. UI 테스트 APK 빌드 성공을 UI 동작 검증 완료로 간주하지 않습니다.

실제 Galaxy Watch와 휴대전화 간 Data Layer 전달·접근성 스크롤 및 기존 설치 위 업데이트는 실행하지 않았습니다. 이번 클라우드에서 생성된 debug 서명은 이전에 배포된 APK의 서명과 다를 수 있습니다. 두 앱은 같은 인증서의 APK를 함께 사용해야 합니다.

## 유지되는 제한

접근성 기반 가상 커서이므로 HID 마우스·hover·우클릭·다중 디스플레이를 제공하지 않습니다. 잠금/차단된 화면이나 접근성 미동의 상태는 조작할 수 없습니다. 직접 터치나 다른 접근성 서비스가 제스처를 취소할 수 있고, Data Layer는 지연 상한을 보장하지 않습니다. 스크롤은 커서 위치의 터치 스와이프로 전달하므로 스크롤 가능한 콘텐츠 위에 커서를 두어야 합니다.
