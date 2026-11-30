"""Wire protocol shared with core/LanSecure.kt. Contains no Windows APIs."""
import base64
import hashlib
import hmac
import math
import os
import struct
from dataclasses import dataclass
from enum import IntEnum
from cryptography.hazmat.primitives.ciphers.aead import AESGCM


class Kind(IntEnum):
    HELLO, STATUS, MOVE, CLICK, DOUBLE_CLICK, LONG_PRESS, DRAG_START, DRAG_END, SCROLL, STOP, CALIBRATE, ZOOM, RECENTS, HOME, BACK, NEXT_TARGET = range(16)


FORMAT = struct.Struct(">IBBHqqqqffi")
ACTIVE, READY, ACK, REJECTED = 1, 2, 8, 16
MAGIC = b"AML1"
AAD = b"airmouse-lan-v1"


@dataclass(frozen=True)
class Packet:
    kind: Kind
    session: int
    sequence: int = 0
    time: int = 0
    echo: int = 0
    x: float = 0.0
    y: float = 0.0
    flags: int = 0
    battery: int = -1

    def encode(self):
        return FORMAT.pack(0x4149524D, 1, self.kind, self.flags, self.session, self.sequence, self.time, self.echo, self.x, self.y, self.battery)

    @classmethod
    def decode(cls, data):
        magic, version, kind, flags, session, sequence, time, echo, x, y, battery = FORMAT.unpack(data)
        if magic != 0x4149524D or version != 1 or sequence < 0 or not -1 <= battery <= 100 or not all(map(math.isfinite, (x, y))):
            raise ValueError("Invalid frame")
        return cls(Kind(kind), session, sequence, time, echo, x, y, flags, battery)


def receive_exact(sock, size):
    data = bytearray()
    while len(data) < size:
        part = sock.recv(size - len(data))
        if not part:
            raise EOFError("Disconnected")
        data.extend(part)
    return bytes(data)


def token_key(token):
    raw = base64.urlsafe_b64decode(token + "=")
    if len(raw) != 32:
        raise ValueError("Invalid pairing key")
    return raw


def new_token():
    return base64.urlsafe_b64encode(os.urandom(32)).decode().rstrip("=")


class SecureChannel:
    def __init__(self, sock, key, server=True):
        self.sock = sock
        own = os.urandom(32)
        if server:
            if receive_exact(sock, 4) != MAGIC:
                raise ValueError("Unsupported protocol")
            peer = receive_exact(sock, 32)
            sock.sendall(MAGIC + own)
            salt = peer + own
        else:
            sock.sendall(MAGIC + own)
            if receive_exact(sock, 4) != MAGIC:
                raise ValueError("Unsupported protocol")
            peer = receive_exact(sock, 32)
            salt = own + peer
        prk = hmac.digest(salt, key, hashlib.sha256)
        client = hmac.digest(prk, b"airmouse/client\x01", hashlib.sha256)
        receiver = hmac.digest(prk, b"airmouse/server\x01", hashlib.sha256)
        self.tx = AESGCM(receiver if server else client)
        self.rx = AESGCM(client if server else receiver)
        self.sent = self.received = 0

    def write(self, packet):
        if self.sent >= 2**63 - 1:
            raise ValueError("Session exhausted")
        nonce = struct.pack(">IQ", 0, self.sent)
        self.sent += 1
        self.sock.sendall(self.tx.encrypt(nonce, packet.encode(), AAD))

    def read(self):
        if self.received >= 2**63 - 1:
            raise ValueError("Session exhausted")
        nonce = struct.pack(">IQ", 0, self.received)
        self.received += 1
        return Packet.decode(self.rx.decrypt(nonce, receive_exact(self.sock, FORMAT.size + 16), AAD))


class InputGate:
    def __init__(self):
        self.session = None
        self.lease = 0
        self.sequence = -1
        self.control_sequence = -1

    def accept(self, packet, now):
        if packet.kind == Kind.HELLO:
            if self.session is None:
                self.session = packet.session
            if packet.session != self.session:
                return False
            self.lease = now + 2_500_000_000
            return True
        if packet.session != self.session or now > self.lease or not -100_000_000 <= now - packet.time <= 250_000_000:
            return False
        motion = packet.kind in (Kind.MOVE, Kind.SCROLL, Kind.ZOOM)
        previous = self.sequence if motion else self.control_sequence
        if packet.sequence <= previous:
            return False
        if motion:
            self.sequence = packet.sequence
        else:
            self.control_sequence = packet.sequence
        return True
