package dev.galaxy.airmouse.core

import java.io.*
import java.net.Socket
import java.net.URI
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class LanPairing(val host: String,val port: Int,val token: String) {
    fun code() = "am1://$host:$port/$token"
    fun key(): ByteArray = Base64.getUrlDecoder().decode(token)
    companion object {
        fun newToken(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
        fun parse(value: String): LanPairing? = try {
            val uri=URI(value.trim())
            val token=uri.path.removePrefix("/")
            if(uri.scheme!="am1" || uri.host.isNullOrBlank() || uri.port !in 1..65535 || uri.userInfo!=null || uri.query!=null || uri.fragment!=null || !token.matches(Regex("[A-Za-z0-9_-]{43}"))) null
            else LanPairing(uri.host,uri.port,token).takeIf { it.key().size==32 }
        } catch (_: Exception) { null }
    }
}

/** Fixed-size authenticated frames. Each connection has fresh 256-bit nonces and
 * HKDF-SHA256 direction keys; AES-GCM counters never repeat within a key.
 * The random 256-bit pairing key is entered locally, never sent over the socket.
 * One reader and one writer per channel; callers close the socket on any error.
 */
class LanSecure private constructor(private val input: DataInputStream,private val output: DataOutputStream,
    private val txKey: ByteArray,private val rxKey: ByteArray) {
    private var tx=0L; private var rx=0L
    fun write(packet: Packet) {
        if(tx==Long.MAX_VALUE) throw IOException("Session exhausted")
        output.write(crypt(Cipher.ENCRYPT_MODE,txKey,tx++,packet.encode())); output.flush()
    }
    fun read(): Packet {
        if(rx==Long.MAX_VALUE) throw IOException("Session exhausted")
        val bytes=ByteArray(Packet.SIZE+16); input.readFully(bytes)
        val decoded=Packet.decode(crypt(Cipher.DECRYPT_MODE,rxKey,rx++,bytes))
        return decoded ?: throw IOException("Invalid input frame")
    }
    companion object {
        private const val MAGIC=0x414D4C31 // AML1
        private val aad="airmouse-lan-v1".toByteArray(Charsets.US_ASCII)
        private fun hmac(key: ByteArray,data: ByteArray) = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key,"HmacSHA256")); doFinal(data)
        }
        private fun crypt(mode: Int,key: ByteArray,sequence: Long,data: ByteArray): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run {
            val nonce=ByteBuffer.allocate(12).putInt(0).putLong(sequence).array()
            init(mode,SecretKeySpec(key,"AES"),GCMParameterSpec(128,nonce)); updateAAD(aad); doFinal(data)
        }
        fun connect(socket: Socket,key: ByteArray,server: Boolean): LanSecure {
            require(key.size==32)
            val input=DataInputStream(socket.getInputStream()); val output=DataOutputStream(socket.getOutputStream())
            val own=ByteArray(32).also { SecureRandom().nextBytes(it) }; val peer=ByteArray(32)
            if(server) {
                if(input.readInt()!=MAGIC) throw IOException("Unsupported protocol")
                input.readFully(peer); output.writeInt(MAGIC); output.write(own); output.flush()
            } else {
                output.writeInt(MAGIC); output.write(own); output.flush()
                if(input.readInt()!=MAGIC) throw IOException("Unsupported protocol")
                input.readFully(peer)
            }
            val salt=if(server) peer+own else own+peer
            val prk=hmac(salt,key)
            fun expand(label: String)=hmac(prk,label.toByteArray(Charsets.US_ASCII)+byteArrayOf(1))
            val client=expand("airmouse/client"); val receiver=expand("airmouse/server")
            return LanSecure(input,output,if(server) receiver else client,if(server) client else receiver)
        }
    }
}
