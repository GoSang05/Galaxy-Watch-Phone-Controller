# LAN v1 입력 프로토콜

송신자는 페어링된 Android 휴대전화, 수신자는 Windows 또는 Android 탭이다. 사용자가 수신 모드를 켜고 임의 256비트 연결키를 로컬로 등록한다. 기본 포트 TCP 40678, TCP_NODELAY, 접속당 하나의 송신자다. 연결키는 네트워크로 전송하지 않는다. 연결 문자열은 `am1://IPv4:PORT/BASE64URL_KEY`이며 비밀로 취급한다.

## 연결과 암호화

1. Client → Server: ASCII `AML1` + CSPRNG 32바이트 client nonce.
2. Server → Client: ASCII `AML1` + CSPRNG 32바이트 server nonce.
3. HKDF-SHA256 Extract: salt = client nonce || server nonce, IKM = 공유 비밀키 32바이트.
4. Expand: `HMAC(PRK, ASCII("airmouse/client") || 0x01)`과 `HMAC(PRK, ASCII("airmouse/server") || 0x01)`. 각각 방향별 32바이트 AES 키.
5. AES-256-GCM, 128비트 tag. AAD = ASCII `airmouse-lan-v1`. nonce = 0인 4바이트 || 방향별 unsigned big-endian 8바이트 프레임 번호. 번호는 접속마다 0부터 증가하고 재사용하지 않는다. 최대 2^63−1 전에 접속을 종료한다.
6. 프레임은 암호문 52바이트 + tag 16바이트, 총 68바이트로 고정한다. 인증·파싱·길이 오류는 연결 종료로 처리한다. 인증 성공 전에는 입력을 실행하지 않는다.

TCP로 순서가 보장되므로 암호화 프레임 번호는 별도로 전송하지 않는다. 누락·재생·수정은 다음 GCM 인증에서 실패한다. 연결마다 새 방향별 키를 사용한다. 임의 비밀번호나 짧은 PIN을 키로 쓰지 않는다. 구현은 플랫폼 Cipher와 cryptography의 AESGCM을 사용하며 독립적인 보안 감사를 받았다고 주장하지 않는다.

## 평문 프레임

`core/Protocol.kt`의 52바이트 big-endian Packet과 같다.

| 오프셋 | 길이 | 값 |
|---|---|---|
| 0 | 4 | AIR M magic 0x4149524D |
| 4 | 1 | version 1 |
| 5 | 1 | Kind ordinal, 기존 값 뒤에 추가만 허용 |
| 6 | 2 | flags |
| 8 | 8 | session |
| 16 | 8 | sequence |
| 24 | 8 | time, 수신자 단조 시계 기준 ns |
| 32 | 8 | echo |
| 40 | 4 | x, finite IEEE754 float |
| 44 | 4 | y, finite IEEE754 float |
| 48 | 4 | battery, −1 또는 0…100 |

첫 HELLO의 time은 송신 시계다. STATUS의 time과 왕복 시간으로 최소 RTT 오프셋을 추정하고 이후 입력은 수신 시계로 변환한다. HELLO는 약 1초, lease 2.5초다. 모든 입력에 STATUS ACK를 보내며 원본 session/sequence/time을 echo한다. READY는 수신기의 잠금·준비 상태, REJECTED는 입력 거부를 나타낸다.

MOVE/SCROLL/ZOOM과 제어 명령의 순번 검사 공간은 분리한다. ZOOM.x는 자연로그 배율 변화이며 양수는 확대다. SCROLL.x/y 양수는 오른쪽/아래쪽 콘텐츠 탐색이며 Android에서는 반대 방향 터치 스트로크, Windows에서는 수평 휠 양수/수직 휠 음수로 매핑한다.

## 검사와 실행 정책

- session 불일치, 만료, 중복·역순 입력 거부.
- 입력 나이 250 ms 초과 또는 미래 100 ms 초과 거부.
- 비유한 좌표·잘못된 enum/version/길이 거부.
- 이동 종류별 최신 프레임, 제어 큐 최대 16. 재접속 시 대기 입력 폐기.
- STOP·연결 종료·수신 중지 때 누른 입력과 커서 해제.
- 수신 탭은 자체 접근성·입력 허용·잠금 해제를 확인한다. Windows는 보안 데스크톱과 UIPI 제한을 따른다.

기기 전환 요청 NEXT_TARGET은 휴대전화에서 처리하며 LAN 수신기로 전달하지 않는다. 기존 CALIBRATE enum은 배포된 ordinal 호환을 위해 남겨 두지만 센서 동작은 없다.
