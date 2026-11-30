package dev.galaxy.airmouse.core

import org.junit.Assert.*
import org.junit.Test
import java.net.*
import java.util.concurrent.*
import javax.crypto.AEADBadTagException

class LanSecureTest {
    @Test fun pairingKeysRoundTripAndRejectMalformedAddresses() {
        val p=LanPairing("192.168.1.10",40678,LanPairing.newToken())
        assertEquals(p,LanPairing.parse(p.code()))
        assertEquals(32,p.key().size)
        for(code in listOf("http://host:123/key","am1://host:0/abc","am1://user@host:123/${p.token}",p.code()+"?log=1",p.code()+"#bad")) assertNull(LanPairing.parse(code))
    }
    @Test fun authenticatedDuplexConnectionTransportsAllInputKinds() {
        val executor=Executors.newSingleThreadExecutor()
        val key=ByteArray(32) { it.toByte() }
        ServerSocket(0,1,InetAddress.getLoopbackAddress()).use { listener ->
            val result=executor.submit<Boolean> {
                listener.accept().use { s ->
                    s.soTimeout=2000
                    val wire=LanSecure.connect(s,key,true)
                    for(kind in Kind.entries) {
                        val p=wire.read(); assertEquals(kind,p.kind); wire.write(p.copy(kind=Kind.STATUS,echo=p.time))
                    }
                }; true
            }
            Socket(InetAddress.getLoopbackAddress(),listener.localPort).use { s ->
                s.soTimeout=2000
                val wire=LanSecure.connect(s,key,false)
                for((i,kind) in Kind.entries.withIndex()) {
                    val p=Packet(kind,7,i.toLong(),123,x=2f,y=-3f,flags=Packet.ACTIVE)
                    wire.write(p); assertEquals(p.copy(kind=Kind.STATUS,echo=123),wire.read())
                }
            }
            assertTrue(result.get(4,TimeUnit.SECONDS))
        }
        executor.shutdownNow()
    }
    @Test fun incorrectPairingKeyIsRejectedBeforeAnyInputIsDecoded() {
        val executor=Executors.newSingleThreadExecutor()
        ServerSocket(0,1,InetAddress.getLoopbackAddress()).use { listener ->
            val result=executor.submit<Boolean> {
                listener.accept().use { s ->
                    s.soTimeout=2000
                    val wire=LanSecure.connect(s,ByteArray(32) { 1 },true)
                    try { wire.read(); false } catch(_: AEADBadTagException) { true }
                }
            }
            Socket(InetAddress.getLoopbackAddress(),listener.localPort).use { s ->
                s.soTimeout=2000
                LanSecure.connect(s,ByteArray(32) { 2 },false).write(Packet(Kind.CLICK,1))
            }
            assertTrue(result.get(4,TimeUnit.SECONDS))
        }
        executor.shutdownNow()
    }
}
