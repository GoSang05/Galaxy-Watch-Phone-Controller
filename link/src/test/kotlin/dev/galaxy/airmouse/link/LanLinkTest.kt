package dev.galaxy.airmouse.link

import dev.galaxy.airmouse.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class LanLinkTest {
    private val ui=Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    @Before fun setup() { Dispatchers.setMain(ui) }
    @After fun cleanup() { Dispatchers.resetMain(); ui.close() }
    private suspend fun await(condition: ()->Boolean) { withTimeout(5000) { while(!condition()) delay(10) } }
    @Test fun relayAcknowledgesControlsConflatesMotionAndReleasesOnDisconnect() = runBlocking {
        val token=LanPairing.newToken(); val input=CopyOnWriteArrayList<Packet>(); val released=AtomicInteger()
        val server=LanServer(LanPairing("",1,token).key(),{true},{input.add(it); true},{released.incrementAndGet()},0)
        server.start(); await { server.boundPort!=0 }
        val client=LanClient(LanPairing("127.0.0.1",server.boundPort,token)); client.start()
        try {
            await { client.state.value.ready }
            repeat(100) { client.send(Packet(Kind.MOVE,1,x=it.toFloat())) }
            await { input.any { it.kind==Kind.MOVE && it.x==99f } }
            assertTrue(input.count { it.kind==Kind.MOVE }<100)
            val ack=CompletableDeferred<Boolean>()
            client.send(Packet(Kind.RECENTS,1)) { ack.complete(it) }
            assertTrue(withTimeout(3000) { ack.await() })
            assertEquals(1,input.count { it.kind==Kind.RECENTS })
            client.close(); await { released.get()>0 }
        } finally { client.close(); server.close(); delay(100) }
    }
    @Test fun receiverLockRejectsInputAndRecoversAfterUnlock() = runBlocking {
        val token=LanPairing.newToken(); val available=AtomicBoolean(true); val input=CopyOnWriteArrayList<Packet>()
        val server=LanServer(LanPairing("",1,token).key(),available::get,{input.add(it); true},{},0)
        server.start(); await { server.boundPort!=0 }
        val client=LanClient(LanPairing("127.0.0.1",server.boundPort,token)); client.start()
        try {
            await { client.state.value.ready }; available.set(false)
            await { !client.state.value.ready }
            val ack=CompletableDeferred<Boolean>(); client.send(Packet(Kind.CLICK,1)) { ack.complete(it) }
            assertFalse(ack.await()); assertTrue(input.isEmpty())
            available.set(true); await { client.state.value.ready }
            val restored=CompletableDeferred<Boolean>(); client.send(Packet(Kind.CLICK,1)) { restored.complete(it) }
            assertTrue(withTimeout(3000) { restored.await() }); assertEquals(1,input.size)
        } finally { client.close(); server.close(); delay(100) }
    }
    @Test fun wrongKeyNeverArmsReceiverOrDeliversInput() = runBlocking {
        val input=CopyOnWriteArrayList<Packet>()
        val server=LanServer(ByteArray(32) { 1 },{true},{input.add(it); true},{},0)
        server.start(); await { server.boundPort!=0 }
        val client=LanClient(LanPairing("127.0.0.1",server.boundPort,java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 2 })))
        client.start()
        try {
            await { client.state.value.message.startsWith("연결 끊김") }
            assertFalse(client.state.value.ready); client.send(Packet(Kind.CLICK,1)); delay(50)
            assertTrue(input.isEmpty()); assertFalse(server.state.value.connected)
        } finally { client.close(); server.close(); delay(100) }
    }
    @Test fun navigationDiscardsMotionQueuedBeforeIt() = runBlocking {
        val token=LanPairing.newToken(); val entered=CountDownLatch(1); val proceed=CountDownLatch(1)
        val input=CopyOnWriteArrayList<Kind>()
        val server=LanServer(LanPairing("",1,token).key(),{true},{
            if(it.kind==Kind.MOVE) { entered.countDown(); proceed.await(2,TimeUnit.SECONDS) }
            input.add(it.kind); true
        },{},0)
        server.start(); await { server.boundPort!=0 }
        val client=LanClient(LanPairing("127.0.0.1",server.boundPort,token)); client.start()
        try {
            await { client.state.value.ready }; client.send(Packet(Kind.MOVE,1,x=1f))
            await { entered.count==0L }
            client.send(Packet(Kind.SCROLL,1,y=40f))
            val ack=CompletableDeferred<Boolean>(); client.send(Packet(Kind.RECENTS,1)) { ack.complete(it) }
            proceed.countDown()
            assertTrue(withTimeout(3000) { ack.await() }); delay(100)
            assertEquals(listOf(Kind.MOVE,Kind.RECENTS),input.toList())
        } finally { proceed.countDown(); client.close(); server.close(); delay(100) }
    }
}
