package app.gedachtgemacht.riegel

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PIN für den Riegel. Gespeichert wird nur ein gesalzener Hash. */
object Pin {
    private const val KEY_HASH = "pin_hash"
    private const val KEY_SALT = "pin_salt"
    private const val KEY_FAILS = "pin_fails"
    private const val KEY_WAIT_UNTIL = "pin_wait_until"

    private const val MAX_FAILS = 5
    private const val WAIT_MINUTES = 5
    private const val ITERATIONS = 20_000

    sealed interface Result {
        data object Ok : Result
        data class Wrong(val left: Int) : Result
        data class Wait(val minutes: Int) : Result
        data object NotSet : Result
    }

    fun isSet(ctx: Context): Boolean = Store.prefs(ctx).contains(KEY_HASH)

    fun set(ctx: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Store.prefs(ctx).edit()
            .putString(KEY_SALT, encode(salt))
            .putString(KEY_HASH, encode(derive(pin, salt)))
            .putInt(KEY_FAILS, 0)
            .putLong(KEY_WAIT_UNTIL, 0L)
            .commit()
    }

    fun check(ctx: Context, pin: String): Result {
        val p = Store.prefs(ctx)
        val salt = p.getString(KEY_SALT, null)?.let { decode(it) } ?: return Result.NotSet
        val hash = p.getString(KEY_HASH, null)?.let { decode(it) } ?: return Result.NotSet

        val now = System.currentTimeMillis()
        val waitUntil = p.getLong(KEY_WAIT_UNTIL, 0L)
        if (now < waitUntil) {
            return Result.Wait(((waitUntil - now) / 60_000L + 1).toInt())
        }

        if (MessageDigest.isEqual(derive(pin, salt), hash)) {
            p.edit().putInt(KEY_FAILS, 0).commit()
            return Result.Ok
        }

        val fails = p.getInt(KEY_FAILS, 0) + 1
        return if (fails >= MAX_FAILS) {
            p.edit()
                .putInt(KEY_FAILS, 0)
                .putLong(KEY_WAIT_UNTIL, now + WAIT_MINUTES * 60_000L)
                .commit()
            Result.Wait(WAIT_MINUTES)
        } else {
            p.edit().putInt(KEY_FAILS, fails).commit()
            Result.Wrong(MAX_FAILS - fails)
        }
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun encode(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)

    private fun decode(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)
}
