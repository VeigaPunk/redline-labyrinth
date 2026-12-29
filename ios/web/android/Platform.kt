// Storage and haptics of the Android framework, answered by the page and by the iOS shell (`GameHost`, HostBridge.swift).
@file:Suppress("unused", "UNUSED_PARAMETER")

package android.content

import android.os.Vibrator

/** `window.GameHost` in the app; absent in a plain browser. */
internal val host: dynamic get() = js("globalThis.GameHost")

class Context {
    val applicationContext get() = this

    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = SharedPreferences(name)
    fun getSystemService(name: String): Any? = if (name == VIBRATOR_SERVICE) Vibrator() else null

    companion object {
        const val MODE_PRIVATE = 0
        const val VIBRATOR_SERVICE = "vibrator"
        const val VIBRATOR_MANAGER_SERVICE = "vibrator_manager"
    }
}

/** One JSON object per file. As on Android, a value of another type than the one asked for is a ClassCastException. */
class SharedPreferences internal constructor(private val name: String) {
    private val values: dynamic = read()

    private fun read(): dynamic {
        val text = if (host != undefined) host.load(name) else js("localStorage").getItem(name)
        return try {
            JSON.parse<dynamic>((text ?: "").unsafeCast<String>().ifEmpty { "{}" })
        } catch (_: Throwable) {
            js("({})")
        }
    }

    private fun value(key: String): Any? = if (js("Object").hasOwn(values, key)) values[key].unsafeCast<Any?>() else null

    fun getInt(key: String, fallback: Int): Int = value(key).let { if (it == null) fallback else it as Int }
    fun getBoolean(key: String, fallback: Boolean): Boolean = value(key).let { if (it == null) fallback else it as Boolean }
    fun getString(key: String, fallback: String?): String? = value(key).let { if (it == null) fallback else it as String }
    fun edit() = Editor()

    inner class Editor {
        private val changes: dynamic = js("({})")

        fun putInt(key: String, value: Int): Editor { changes[key] = value; return this }
        fun putBoolean(key: String, value: Boolean): Editor { changes[key] = value; return this }
        fun putString(key: String, value: String?): Editor { changes[key] = value; return this }

        fun apply() {
            js("Object").assign(values, changes)
            val text = JSON.stringify(values)
            if (host != undefined) host.save(name, text) else js("localStorage").setItem(name, text)
        }
    }
}
