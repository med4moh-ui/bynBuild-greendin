package com.debtledger.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_prefs")

enum class SummaryMode { OFF, DAILY, WEEKLY }

data class NotifSettings(
    val dueReminder: Boolean = false,
    val limitAlert: Boolean = false,
    val supplierDue: Boolean = false,
    val summary: SummaryMode = SummaryMode.OFF,
    val lastSummaryDay: Long = 0L,
) {
    val anyEnabled: Boolean get() = dueReminder || limitAlert || supplierDue || summary != SummaryMode.OFF
}

/** نتيجة فحص الرمز: ok، أو waitMs > 0 عندما يكون الإدخال موقوفًا مؤقتًا بعد محاولات فاشلة. */
data class PinCheck(val ok: Boolean, val waitMs: Long)

@Singleton
class PrefsStore @Inject constructor(@ApplicationContext private val context: Context) {
    private object K {
        val due = booleanPreferencesKey("n_due")
        val limit = booleanPreferencesKey("n_limit")
        val supplier = booleanPreferencesKey("n_supplier")
        val summary = stringPreferencesKey("n_summary")
        val lastSummary = longPreferencesKey("n_last_summary")
        val pinHash = stringPreferencesKey("pin_hash")
        val pinSalt = stringPreferencesKey("pin_salt")
        val pinAlgo = stringPreferencesKey("pin_algo")
        val pinFails = intPreferencesKey("pin_fails")
        val pinLockedUntil = longPreferencesKey("pin_locked_until")
    }

    private companion object {
        const val ITERATIONS = 120_000
        const val FREE_ATTEMPTS = 5
    }

    private fun Preferences.toNotif() = NotifSettings(
        dueReminder = this[K.due] ?: false,
        limitAlert = this[K.limit] ?: false,
        supplierDue = this[K.supplier] ?: false,
        summary = runCatching { SummaryMode.valueOf(this[K.summary] ?: "OFF") }.getOrDefault(SummaryMode.OFF),
        lastSummaryDay = this[K.lastSummary] ?: 0L,
    )

    val notif: Flow<NotifSettings> = context.dataStore.data.map { it.toNotif() }

    suspend fun updateNotif(transform: (NotifSettings) -> NotifSettings) {
        context.dataStore.edit { p ->
            val n = transform(p.toNotif())
            p[K.due] = n.dueReminder
            p[K.limit] = n.limitAlert
            p[K.supplier] = n.supplierDue
            p[K.summary] = n.summary.name
            p[K.lastSummary] = n.lastSummaryDay
        }
    }

    val lockEnabled: Flow<Boolean> = context.dataStore.data.map { it[K.pinHash] != null }

    private fun legacyHash(salt: String, pin: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + ":" + pin).toByteArray())
            .joinToString("") { "%02x".format(it) }

    private fun pbkdf2(pin: String, saltB64: String): String {
        val spec = PBEKeySpec(pin.toCharArray(), Base64.getDecoder().decode(saltB64), ITERATIONS, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Base64.getEncoder().encodeToString(key)
    }

    private fun newSalt(): String =
        Base64.getEncoder().encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) })

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    suspend fun setPin(pin: String) {
        val salt = newSalt()
        val hash = withContext(Dispatchers.Default) { pbkdf2(pin, salt) }
        context.dataStore.edit { p ->
            p[K.pinSalt] = salt
            p[K.pinHash] = hash
            p[K.pinAlgo] = "pbkdf2"
            p[K.pinFails] = 0
            p[K.pinLockedUntil] = 0L
        }
    }

    suspend fun clearPin() {
        context.dataStore.edit { p ->
            p.remove(K.pinHash)
            p.remove(K.pinSalt)
            p.remove(K.pinAlgo)
            p.remove(K.pinFails)
            p.remove(K.pinLockedUntil)
        }
    }

    suspend fun verifyPin(pin: String): PinCheck {
        val p = context.dataStore.data.first()
        val now = System.currentTimeMillis()
        val until = p[K.pinLockedUntil] ?: 0L
        if (until > now) return PinCheck(false, until - now)
        val salt = p[K.pinSalt] ?: return PinCheck(false, 0L)
        val stored = p[K.pinHash] ?: return PinCheck(false, 0L)
        val legacy = p[K.pinAlgo] != "pbkdf2"
        val ok = withContext(Dispatchers.Default) {
            constantTimeEquals(if (legacy) legacyHash(salt, pin) else pbkdf2(pin, salt), stored)
        }
        if (ok) {
            if (legacy) setPin(pin)
            context.dataStore.edit { e ->
                e[K.pinFails] = 0
                e[K.pinLockedUntil] = 0L
            }
            return PinCheck(true, 0L)
        }
        val fails = (p[K.pinFails] ?: 0) + 1
        val wait = if (fails >= FREE_ATTEMPTS) min(30_000L * (1L shl min(fails - FREE_ATTEMPTS, 5)), 900_000L) else 0L
        context.dataStore.edit { e ->
            e[K.pinFails] = fails
            e[K.pinLockedUntil] = if (wait > 0) now + wait else 0L
        }
        return PinCheck(false, wait)
    }
}
