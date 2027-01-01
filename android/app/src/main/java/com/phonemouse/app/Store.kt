package com.phonemouse.app

import android.content.Context
import com.phonemouse.core.Crypto
import com.phonemouse.core.SavedMac
import com.phonemouse.core.hex
import com.phonemouse.core.unhex
import org.json.JSONArray
import org.json.JSONObject

/** Paired Macs and settings, in this app's private storage (left out of backups in the manifest). */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("mouse", Context.MODE_PRIVATE)

    val phoneId: ByteArray = (prefs.getString("phoneId", null) ?: Crypto.random(16).hex().also { prefs.edit().putString("phoneId", it).apply() }).unhex()

    fun macs(): List<SavedMac> = try {
        val a = JSONArray(prefs.getString("macs", "[]"))
        List(a.length()) { a.getJSONObject(it) }.map { SavedMac(it.getString("id"), it.getString("name"), it.getString("host"), it.getInt("port"), it.getString("key").unhex()) }
    } catch (_: Exception) { emptyList() }

    /** The Mac used last comes first. */
    fun save(mac: SavedMac) = write(listOf(mac) + macs().filter { it.id != mac.id })
    fun forget(id: String) = write(macs().filter { it.id != id })

    private fun write(macs: List<SavedMac>) {
        val a = JSONArray()
        macs.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("host", it.host).put("port", it.port).put("key", it.key.hex())) }
        prefs.edit().putString("macs", a.toString()).apply()
    }

    fun int(name: String, default: Int) = prefs.getInt(name, default)
    fun flag(name: String, default: Boolean) = prefs.getBoolean(name, default)
    fun set(name: String, value: Int) = prefs.edit().putInt(name, value).apply()
    fun set(name: String, value: Boolean) = prefs.edit().putBoolean(name, value).apply()
}
