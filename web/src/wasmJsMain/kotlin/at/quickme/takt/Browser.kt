@file:OptIn(ExperimentalWasmJsInterop::class)

package at.quickme.takt

import kotlinx.coroutines.await
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsString
import kotlin.js.Promise
import kotlin.js.js

internal fun localGet(key: String): String? = js("localStorage.getItem(key)")
internal fun localSet(key: String, data: String): Unit = js("localStorage.setItem(key, data)")
internal fun localRemove(key: String): Unit = js("localStorage.removeItem(key)")
internal fun outboxKeys(): String = js("Object.keys(localStorage).filter(k => k.startsWith('takt.outbox.')).join(',')")
internal fun sessionCode(): String? = js("sessionStorage.getItem('takt.pairing')")
internal fun keepForTab(code: String): Unit = js("sessionStorage.setItem('takt.pairing', code)")
internal fun signOut(): Unit = js("{ sessionStorage.removeItem('takt.pairing'); location.reload(); }")
internal fun showApp(): Unit = js("document.getElementById('startup')?.remove()")
internal fun active(): Boolean = js("document.visibilityState === 'visible'")
internal fun preventClose(saving: Boolean): Unit = js("""
    { window.onbeforeunload = saving ? (event) => {
        event.preventDefault();
        event.returnValue = '';
    } : null; }
""")
internal fun askNotifications(): Unit = js("""
    { if ('Notification' in window) Notification.requestPermission(); }
""")
internal fun permission(): String = js("'Notification' in window ? Notification.permission : 'unsupported'")
internal fun notifyFocus(): Unit = js("""
    { try { new Notification('Takt', { body: 'Zeit ist um. Schritt sichern und Pause machen.', tag: 'takt-focus' }); } catch (_) {} }
""")

private fun localTime(): String = js("""
    (() => {
        const d = new Date(), pad = n => String(n).padStart(2, '0');
        const date = [d.getFullYear(),pad(d.getMonth()+1),pad(d.getDate())].join('-');
        return [date, d.getDay() || 7, d.getHours()*60+d.getMinutes(), d.getTime(),
            d.toLocaleDateString('de-AT', { weekday: 'long', month: 'long', day: 'numeric' })].join('|');
    })()
""")

internal fun plusDays(day: String, count: Int): String = js("""
    (() => {
        const d = new Date(day + 'T00:00:00Z');
        d.setUTCDate(d.getUTCDate() + count);
        return d.toISOString().slice(0, 10);
    })()
""")

internal fun browserTime(): Moment {
    val (day, weekday, minute, ms, label) = localTime().split('|')
    return Moment(day, plusDays(day, 1), plusDays(day, 1 - weekday.toInt()), weekday.toInt(),
        minute.toInt(), ms.toLong(), label)
}

// The same packet format as the installed clients: 12-byte IV, ciphertext and GCM tag.
// The change UUID is authenticated as additional data. All crypto is delegated to Web Crypto.
private fun digest(code: String): Promise<JsString> = js("""
    (async () => {
        const raw = Uint8Array.from(code.match(/../g), h => parseInt(h, 16));
        const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', raw));
        return Array.from(digest, b => b.toString(16).padStart(2,'0')).join('');
    })()
""")

private fun packet(code: String, id: String, text: String, writing: Boolean): Promise<JsString> = js("""
    (async () => {
        const encoder = new TextEncoder();
        const raw = Uint8Array.from(code.match(/../g), h => parseInt(h, 16));
        const key = await crypto.subtle.importKey('raw', raw, 'AES-GCM', false, ['encrypt','decrypt']);
        const bytes = writing ? encoder.encode(text) : Uint8Array.from(atob(text), c => c.charCodeAt(0));
        const iv = writing ? crypto.getRandomValues(new Uint8Array(12)) : bytes.subarray(0,12);
        const params = {name: 'AES-GCM', iv, additionalData: encoder.encode(id), tagLength: 128};
        if (!writing) return new TextDecoder().decode(await crypto.subtle.decrypt(params, key, bytes.subarray(12)));
        const cipher = new Uint8Array(await crypto.subtle.encrypt(params, key, bytes));
        let result = String.fromCharCode(...iv);
        for (let i=0; i<cipher.length; i+=8192) result += String.fromCharCode(...cipher.subarray(i,i+8192));
        return btoa(result);
    })()
""")

private fun request(token: String, suffix: String, body: String?): Promise<JsString> = js("""
    (async () => {
        const response = await fetch('/v1/changes' + suffix, {
            method: body === null ? 'GET' : 'PUT',
            body, credentials: 'omit', cache: 'no-store', redirect: 'error',
            headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/octet-stream' },
            signal: AbortSignal.timeout(15000)
        });
        if (response.status === 401) return 'unauthorized';
        if (!response.ok) throw new Error('Sync unavailable');
        return await response.text();
    })()
""")

internal class Unpaired : Exception()

internal class BrowserSync private constructor(val code: String, private val token: String) {
    companion object {
        suspend fun create(code: String) = BrowserSync(code, digest(code).await<JsString>().toString())
    }

    suspend fun encrypt(entry: Entry) =
        packet(code, entry.id, json.encodeToString(entry), true).await<JsString>().toString()

    suspend fun decrypt(id: String, value: String): Entry {
        val text = packet(code, id, value, false).await<JsString>().toString()
        return json.decodeFromString<Entry>(text).also { require(it.id == id) }
    }

    private suspend fun call(path: String, body: String? = null): String {
        val answer = request(token, path, body).await<JsString>().toString()
        if (answer == "unauthorized") throw Unpaired()
        return answer
    }

    suspend fun upload(id: String, value: String) { call("/$id", value) }

    suspend fun pull(after: Long): List<Pair<Long, Entry>> {
        val page = mutableListOf<Pair<Long, Entry>>()
        for (line in call("?after=$after").lineSequence()) {
            if (line.isBlank()) continue
            val (sequence, id, value) = line.split(' ', limit = 3)
            page += sequence.toLong() to decrypt(id, value)
        }
        return page
    }
}
