package com.example.auth

import android.content.Context
import android.util.Base64
import com.example.security.SecurityEngine
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

enum class OtpPurpose(val title: String) {
    VERIFY_EMAIL("Email Verification"),
    PASSWORD_RESET("Password Recovery")
}

sealed interface OtpVerifyResult {
    data class Verified(val email: String, val purpose: OtpPurpose) : OtpVerifyResult
    data class Failed(
        val reason: String,
        val remainingAttempts: Int = 0,
        val isExpiredOrLocked: Boolean = false
    ) : OtpVerifyResult
}

data class OtpChallengeSummary(
    val email: String,
    val purpose: OtpPurpose,
    val expiresAtMs: Long,
    val resendAvailableAtMs: Long,
    val remainingAttempts: Int
)

/**
 * Cryptographically random 6-digit OTP generator and salted SHA-256 challenge vault.
 * Codes are never persisted in plaintext; challenges expire after 10 minutes and lock after 5 bad tries.
 */
object OtpVault {

    private const val PREFS_NAME = "lereon_otp_vault"
    private const val KEY_PREFIX = "challenge_"
    const val OTP_TTL_MS = 10 * 60 * 1000L
    const val RESEND_COOLDOWN_MS = 60 * 1000L
    const val MAX_ATTEMPTS = 5

    private val secureRandom = SecureRandom()

    fun generateSixDigitCode(): String {
        val number = secureRandom.nextInt(1_000_000)
        return String.format(Locale.US, "%06d", number)
    }

    fun issueChallenge(
        context: Context,
        email: String,
        purpose: OtpPurpose,
        nowMs: Long = System.currentTimeMillis()
    ): Result<Pair<String, OtpChallengeSummary>> {
        val normalizedEmail = email.trim().lowercase()
        if (normalizedEmail.isBlank() || !normalizedEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storageKey = storageKey(normalizedEmail, purpose)
        val existing = loadChallengeRecord(prefs.getString(storageKey, null))
        if (existing != null && nowMs < existing.resendAvailableAtMs) {
            val waitSec = ((existing.resendAvailableAtMs - nowMs) / 1000L).coerceAtLeast(1L)
            return Result.failure(IllegalStateException("Please wait ${waitSec}s before requesting another code."))
        }

        val code = generateSixDigitCode()
        val saltBytes = ByteArray(16).also { secureRandom.nextBytes(it) }
        val saltB64 = Base64.encodeToString(saltBytes, Base64.NO_WRAP)
        val hashB64 = hashOtp(saltB64, normalizedEmail, purpose, code)
        val expiresAt = nowMs + OTP_TTL_MS
        val resendAt = nowMs + RESEND_COOLDOWN_MS

        val json = JSONObject().apply {
            put("email", normalizedEmail)
            put("purpose", purpose.name)
            put("salt", saltB64)
            put("hash", hashB64)
            put("expiresAt", expiresAt)
            put("resendAt", resendAt)
            put("attempts", 0)
        }.toString()

        prefs.edit().putString(storageKey, SecurityEngine.encryptSecret(json)).apply()

        return Result.success(
            code to OtpChallengeSummary(
                email = normalizedEmail,
                purpose = purpose,
                expiresAtMs = expiresAt,
                resendAvailableAtMs = resendAt,
                remainingAttempts = MAX_ATTEMPTS
            )
        )
    }

    fun verifyChallenge(
        context: Context,
        email: String,
        purpose: OtpPurpose,
        candidateCode: String,
        nowMs: Long = System.currentTimeMillis()
    ): OtpVerifyResult {
        val normalizedEmail = email.trim().lowercase()
        val cleanCode = candidateCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return OtpVerifyResult.Failed("Enter the full 6-digit verification code.", MAX_ATTEMPTS)
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storageKey = storageKey(normalizedEmail, purpose)
        val record = loadChallengeRecord(prefs.getString(storageKey, null))
            ?: return OtpVerifyResult.Failed(
                reason = "No active OTP found for $normalizedEmail. Request a new code.",
                remainingAttempts = 0,
                isExpiredOrLocked = true
            )

        if (nowMs > record.expiresAtMs) {
            prefs.edit().remove(storageKey).apply()
            return OtpVerifyResult.Failed(
                reason = "This 6-digit code expired. Request a fresh code.",
                remainingAttempts = 0,
                isExpiredOrLocked = true
            )
        }

        if (record.attempts >= MAX_ATTEMPTS) {
            prefs.edit().remove(storageKey).apply()
            return OtpVerifyResult.Failed(
                reason = "Too many incorrect attempts. Request a new verification code.",
                remainingAttempts = 0,
                isExpiredOrLocked = true
            )
        }

        val candidateHash = Base64.decode(hashOtp(record.salt, normalizedEmail, purpose, cleanCode), Base64.NO_WRAP)
        val storedHash = Base64.decode(record.hash, Base64.NO_WRAP)
        val matches = MessageDigest.isEqual(candidateHash, storedHash)

        if (matches) {
            prefs.edit().remove(storageKey).apply()
            return OtpVerifyResult.Verified(normalizedEmail, purpose)
        }

        val nextAttempts = record.attempts + 1
        val remaining = (MAX_ATTEMPTS - nextAttempts).coerceAtLeast(0)
        if (remaining == 0) {
            prefs.edit().remove(storageKey).apply()
            return OtpVerifyResult.Failed(
                reason = "Too many incorrect attempts. Request a new verification code.",
                remainingAttempts = 0,
                isExpiredOrLocked = true
            )
        }

        val updatedJson = JSONObject().apply {
            put("email", normalizedEmail)
            put("purpose", purpose.name)
            put("salt", record.salt)
            put("hash", record.hash)
            put("expiresAt", record.expiresAtMs)
            put("resendAt", record.resendAvailableAtMs)
            put("attempts", nextAttempts)
        }.toString()
        prefs.edit().putString(storageKey, SecurityEngine.encryptSecret(updatedJson)).apply()

        return OtpVerifyResult.Failed(
            reason = "Incorrect 6-digit code. $remaining attempt(s) remaining.",
            remainingAttempts = remaining,
            isExpiredOrLocked = false
        )
    }

    fun clearChallenge(context: Context, email: String, purpose: OtpPurpose) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(storageKey(email.trim().lowercase(), purpose)).apply()
    }

    private fun storageKey(email: String, purpose: OtpPurpose): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${purpose.name}:$email".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        return "$KEY_PREFIX$hex"
    }

    private fun hashOtp(salt: String, email: String, purpose: OtpPurpose, code: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("$salt:$email:${purpose.name}:$code".toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private data class StoredChallenge(
        val salt: String,
        val hash: String,
        val expiresAtMs: Long,
        val resendAvailableAtMs: Long,
        val attempts: Int
    )

    private fun loadChallengeRecord(rawStored: String?): StoredChallenge? {
        if (rawStored.isNullOrBlank()) return null
        val decrypted = SecurityEngine.decryptSecret(rawStored)
        if (decrypted.isBlank()) return null
        return try {
            val obj = JSONObject(decrypted)
            StoredChallenge(
                salt = obj.optString("salt"),
                hash = obj.optString("hash"),
                expiresAtMs = obj.optLong("expiresAt", 0L),
                resendAvailableAtMs = obj.optLong("resendAt", 0L),
                attempts = obj.optInt("attempts", 0)
            )
        } catch (_: Exception) {
            null
        }
    }
}
