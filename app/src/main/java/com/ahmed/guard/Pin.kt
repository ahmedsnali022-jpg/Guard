package com.ahmed.guard

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The lock password. Only a salted PBKDF2 hash is stored, never the password
 * itself, and none of it is written into the settings export.
 */
object Pin {
    private const val KEY_HASH = "pin_hash"
    private const val KEY_SALT = "pin_salt"
    private const val KEY_FAILS = "pin_fails"
    private const val KEY_WAIT = "pin_wait"
    private const val KEY_ITER = "pin_iter"

    /** Length limits, used by every screen that asks for the password. */
    const val MIN_LEN = 4
    const val MAX_LEN = 128

    /** How hard the hash is, stored per phone so it can be raised without a reset. */
    private const val ITERATIONS = 120_000
    private const val OLD_ITERATIONS = 20_000

    /** Free tries before a wait starts, then a growing wait for each further try. */
    private const val FREE_TRIES = 2
    private val WAITS_MS = longArrayOf(30_000L, 60_000L, 5 * 60_000L, 15 * 60_000L, 60 * 60_000L)

    sealed interface Result {
        data object Ok : Result
        data class Wrong(val left: Int) : Result
        data class Wait(val minutes: Int) : Result
        data object NotSet : Result
        data object BadLength : Result
        data object Mismatch : Result
    }

    fun isSet(ctx: Context): Boolean = Store.prefs(ctx).contains(KEY_HASH)

    fun acceptable(text: String): Boolean = text.length in MIN_LEN..MAX_LEN

    fun set(ctx: Context, text: String): Boolean {
        if (!acceptable(text)) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Store.prefs(ctx).edit()
            .putString(KEY_SALT, encode(salt))
            .putString(KEY_HASH, encode(derive(text, salt, ITERATIONS)))
            .putInt(KEY_ITER, ITERATIONS)
            .putInt(KEY_FAILS, 0)
            .commit()
        return true
    }

    /** Replaces the password, and only after the current one is proven. */
    fun change(ctx: Context, old: String, fresh: String): Result {
        if (!isSet(ctx)) return Result.NotSet
        val checked = check(ctx, old)
        if (checked !is Result.Ok) return checked
        if (!acceptable(fresh)) return Result.BadLength
        return if (set(ctx, fresh)) Result.Ok else Result.BadLength
    }

    fun check(ctx: Context, text: String): Result {
        val p = Store.prefs(ctx)
        val salt = p.getString(KEY_SALT, null)?.let { decode(it) } ?: return Result.NotSet
        val hash = p.getString(KEY_HASH, null)?.let { decode(it) } ?: return Result.NotSet

        val waitLeft = Monotonic.remaining(ctx, KEY_WAIT)
        if (waitLeft > 0) {
            return Result.Wait(((waitLeft + 59_999L) / 60_000L).toInt().coerceAtLeast(1))
        }

        val stored = p.getInt(KEY_ITER, OLD_ITERATIONS)
        if (MessageDigest.isEqual(derive(text, salt, stored), hash)) {
            p.edit().putInt(KEY_FAILS, 0).commit()
            // A password hashed at the old cost is quietly re-hashed at the new one.
            if (stored != ITERATIONS) set(ctx, text)
            return Result.Ok
        }

        val fails = p.getInt(KEY_FAILS, 0) + 1
        p.edit().putInt(KEY_FAILS, fails).commit()
        if (fails <= FREE_TRIES) return Result.Wrong(FREE_TRIES + 1 - fails)
        val wait = WAITS_MS[minOf(fails - FREE_TRIES - 1, WAITS_MS.size - 1)]
        Monotonic.set(ctx, KEY_WAIT, wait)
        return Result.Wait(((wait + 59_999L) / 60_000L).toInt().coerceAtLeast(1))
    }

    private fun derive(text: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(text.toCharArray(), salt, iterations, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun encode(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)

    private fun decode(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)
}
