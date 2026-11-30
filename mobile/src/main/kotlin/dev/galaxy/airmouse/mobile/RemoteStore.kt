package dev.galaxy.airmouse.mobile

import android.content.Context
import dev.galaxy.airmouse.core.LanPairing
import dev.galaxy.airmouse.link.LanState
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class RemoteTarget(val id: String,val name: String,val code: String)
data class RemoteSettings(val receiver: Boolean=false,val selected: String="",val targets: List<RemoteTarget> = emptyList())
class RemoteStore(context: Context) {
    private val prefs=context.applicationContext.getSharedPreferences("remote-devices",Context.MODE_PRIVATE)
    val state=MutableStateFlow(read())
    val receiverToken: String=prefs.getString("receiver-key",null) ?: LanPairing.newToken().also { prefs.edit().putString("receiver-key",it).apply() }
    private fun read(): RemoteSettings {
        val targets=runCatching {
            val a=JSONArray(prefs.getString("targets","[]"))
            (0 until a.length()).mapNotNull { i ->
                val o=a.getJSONObject(i); val code=o.getString("code")
                if(LanPairing.parse(code)==null) null else RemoteTarget(o.getString("id"),o.getString("name"),code)
            }.take(8)
        }.getOrDefault(emptyList())
        return RemoteSettings(prefs.getBoolean("receiver",false),prefs.getString("selected","").orEmpty().takeIf { id -> targets.any { it.id==id } }.orEmpty(),targets)
    }
    fun update(s: RemoteSettings) {
        val a=JSONArray(); s.targets.forEach { a.put(JSONObject().put("id",it.id).put("name",it.name).put("code",it.code)) }
        prefs.edit().putBoolean("receiver",s.receiver).putString("selected",s.selected).putString("targets",a.toString()).apply()
        state.value=s
    }
    fun add(name: String,code: String): Boolean {
        val pairing=LanPairing.parse(code) ?: return false
        val s=state.value
        if(s.targets.size>=8) return false
        update(s.copy(targets=s.targets+RemoteTarget(UUID.randomUUID().toString(),name.trim().take(40).ifEmpty { pairing.host },pairing.code())))
        return true
    }
    fun next() {
        val s=state.value
        val ids=listOf("")+s.targets.map { it.id }
        update(s.copy(selected=ids[(ids.indexOf(s.selected)+1)%ids.size]))
    }
    fun refresh() { state.value=read() }
}

object NetworkBridge {
    val state=MutableStateFlow(LanState(message="휴대전화 제어"))
}
