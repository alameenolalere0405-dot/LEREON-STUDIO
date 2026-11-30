package com.example.auth

import com.example.BuildConfig
import com.example.data.local.UserSettings
import com.example.security.SecurityEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class OtpMailerNotConfiguredException(message: String) : IllegalStateException(message)

data class ResolvedMailerConfig(
    val preferredProvider: String,
    val resendApiKey: String,
    val fromEmail: String,
    val emailJsServiceId: String,
    val emailJsTemplateId: String,
    val emailJsPublicKey: String
) {
    val hasResend: Boolean get() = resendApiKey.isNotBlank() && fromEmail.isNotBlank()
    val hasEmailJs: Boolean
        get() = emailJsServiceId.isNotBlank() &&
            emailJsTemplateId.isNotBlank() &&
            emailJsPublicKey.isNotBlank()
    val isAnyConfigured: Boolean get() = hasResend || hasEmailJs
}

/**
 * Branded Lereon Studio 6-digit OTP email sender via Resend API or EmailJS REST API.
 * Completely eliminates unbranded Firebase action link emails exposing personal account names.
 */
object EmailOtpService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private fun cleanSecret(raw: String): String {
        val trimmed = raw.trim().trim('"')
        return if (
            trimmed.isBlank() ||
            trimmed.startsWith("REPLACE_WITH_", ignoreCase = true) ||
            trimmed.equals("null", ignoreCase = true)
        ) "" else trimmed
    }

    fun resolveMailerConfig(settings: UserSettings? = null): ResolvedMailerConfig {
        val buildResendKey = cleanSecret(BuildConfig.RESEND_API_KEY)
        val buildFromEmail = cleanSecret(BuildConfig.LEREON_OTP_FROM_EMAIL)
        val buildEmailJsSvc = cleanSecret(BuildConfig.EMAILJS_SERVICE_ID)
        val buildEmailJsTpl = cleanSecret(BuildConfig.EMAILJS_TEMPLATE_ID)
        val buildEmailJsKey = cleanSecret(BuildConfig.EMAILJS_PUBLIC_KEY)

        val resendKey = settings?.resendApiKey?.trim()?.takeIf { it.isNotBlank() } ?: buildResendKey
        val fromEmail = settings?.otpFromEmail?.trim()?.takeIf { it.isNotBlank() }
            ?: buildFromEmail.ifBlank { "Lereon Studio <onboarding@resend.dev>" }
        val ejSvc = settings?.emailJsServiceId?.trim()?.takeIf { it.isNotBlank() } ?: buildEmailJsSvc
        val ejTpl = settings?.emailJsTemplateId?.trim()?.takeIf { it.isNotBlank() } ?: buildEmailJsTpl
        val ejKey = settings?.emailJsPublicKey?.trim()?.takeIf { it.isNotBlank() } ?: buildEmailJsKey
        val rawPref = settings?.otpMailerProvider?.trim()?.uppercase().orEmpty()
        val hasEmailJsCreds = ejSvc.isNotBlank() && ejTpl.isNotBlank() && ejKey.isNotBlank()
        val hasResendCreds = resendKey.isNotBlank() && fromEmail.isNotBlank()
        val pref = when {
            rawPref == "EMAILJS" -> "EMAILJS"
            rawPref == "RESEND" && !hasResendCreds && hasEmailJsCreds -> "EMAILJS"
            rawPref.isBlank() && hasEmailJsCreds && !hasResendCreds -> "EMAILJS"
            rawPref.isNotBlank() -> rawPref
            hasEmailJsCreds -> "EMAILJS"
            else -> "RESEND"
        }

        return ResolvedMailerConfig(
            preferredProvider = pref,
            resendApiKey = resendKey,
            fromEmail = fromEmail,
            emailJsServiceId = ejSvc,
            emailJsTemplateId = ejTpl,
            emailJsPublicKey = ejKey
        )
    }

    internal fun buildResendPayload(
        fromEmail: String,
        toEmail: String,
        otpCode: String,
        purpose: OtpPurpose,
        recipientName: String
    ): JSONObject {
        val subject = "Your Lereon Studio ${purpose.title} Code: $otpCode"
        val displayFrom = if (fromEmail.contains("<")) fromEmail else "Lereon Studio <$fromEmail>"
        return JSONObject().apply {
            put("from", displayFrom)
            put("to", JSONArray().apply { put(toEmail.trim()) })
            put("subject", subject)
            put("html", buildBrandedHtml(otpCode, purpose, recipientName))
            put("text", buildBrandedPlainText(otpCode, purpose, recipientName))
        }
    }

    internal fun buildEmailJsPayload(
        serviceId: String,
        templateId: String,
        publicKey: String,
        toEmail: String,
        otpCode: String,
        purpose: OtpPurpose,
        recipientName: String
    ): JSONObject {
        val cleanEmail = toEmail.trim()
        val expiryFormatted = SimpleDateFormat("h:mm a", Locale.US)
            .format(Date(System.currentTimeMillis() + 10 * 60_000L))
        return JSONObject().apply {
            put("service_id", serviceId)
            put("template_id", templateId)
            put("user_id", publicKey)
            put("template_params", JSONObject().apply {
                put("to_email", cleanEmail)
                put("email", cleanEmail)
                put("user_email", cleanEmail)
                put("user_name", recipientName.ifBlank { cleanEmail.substringBefore("@") })
                put("app_name", "Lereon Studio")
                put("company_name", "LEREON Technologies")
                put("otp_code", otpCode)
                put("passcode", otpCode)
                put("time", expiryFormatted)
                put("purpose", purpose.title)
                put("expires_minutes", "10")
                put("subject", "Your Lereon Studio ${purpose.title} Code: $otpCode")
                put("message", buildBrandedPlainText(otpCode, purpose, recipientName))
            })
        }
    }

    internal fun buildBrandedPlainText(
        otpCode: String,
        purpose: OtpPurpose,
        recipientName: String
    ): String {
        val greetingName = recipientName.ifBlank { "Developer" }
        return """
            Hello $greetingName,

            Your Lereon Studio ${purpose.title} 6-digit verification code is:

            $otpCode

            This code expires in 10 minutes. Never share this code with anyone.
            If you did not request this in Lereon Studio, you can safely ignore this message.

            Thanks,
            Lereon Studio Team — LEREON Technologies
            https://lereontech.netlify.app
        """.trimIndent()
    }

    internal fun buildBrandedHtml(
        otpCode: String,
        purpose: OtpPurpose,
        recipientName: String
    ): String {
        val safeName = recipientName.ifBlank { "Developer" }
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        return """
            <!DOCTYPE html>
            <html>
            <body style="margin:0;padding:24px;background:#0F0F16;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#E8EAF6;">
              <div style="max-width:480px;margin:0 auto;background:#171725;border:1px solid #2D2D46;border-radius:16px;padding:28px;">
                <div style="font-size:12px;letter-spacing:1.4px;text-transform:uppercase;color:#00E5FF;font-weight:700;">LEREON STUDIO • LEREON TECHNOLOGIES</div>
                <h2 style="margin:10px 0 8px 0;color:#FFFFFF;font-size:20px;">${purpose.title}</h2>
                <p style="margin:0 0 18px 0;color:#B8B8D0;font-size:14px;line-height:1.5;">
                  Hello $safeName, enter this 6-digit verification code in <strong>Lereon Studio</strong> to continue:
                </p>
                <div style="background:#0E111A;border:1px solid #00E5FF;border-radius:12px;padding:18px;text-align:center;margin:18px 0;">
                  <span style="font-family:monospace;font-size:32px;font-weight:800;letter-spacing:8px;color:#00E5FF;">$otpCode</span>
                </div>
                <p style="margin:0 0 14px 0;color:#9EA0B8;font-size:12px;line-height:1.5;">
                  This code expires in <strong>10 minutes</strong>. If you did not request this, you can safely ignore this email.
                </p>
                <hr style="border:none;border-top:1px solid #2A2A40;margin:18px 0;" />
                <div style="font-size:12px;color:#8C8CA8;">
                  Thanks,<br/>
                  <strong style="color:#FFFFFF;">Lereon Studio Team</strong> • <a href="https://lereontech.netlify.app" style="color:#00E5FF;text-decoration:none;">lereontech.netlify.app</a>
                </div>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    suspend fun sendOtpEmail(
        toEmail: String,
        otpCode: String,
        purpose: OtpPurpose,
        recipientName: String,
        settings: UserSettings? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val cfg = resolveMailerConfig(settings)
        if (!cfg.isAnyConfigured) {
            return@withContext Result.failure(
                OtpMailerNotConfiguredException(
                    "Branded OTP email delivery needs EmailJS (EMAILJS_SERVICE_ID, EMAILJS_TEMPLATE_ID, EMAILJS_PUBLIC_KEY) or Resend (RESEND_API_KEY) in AI Studio Secrets or OTP Mailer Settings."
                )
            )
        }

        val useEmailJsFirst = cfg.preferredProvider == "EMAILJS" && cfg.hasEmailJs
        if (useEmailJsFirst) {
            sendViaEmailJs(cfg, toEmail, otpCode, purpose, recipientName)
        } else if (cfg.hasResend) {
            sendViaResend(cfg, toEmail, otpCode, purpose, recipientName)
        } else {
            sendViaEmailJs(cfg, toEmail, otpCode, purpose, recipientName)
        }
    }

    private fun sendViaResend(
        cfg: ResolvedMailerConfig,
        toEmail: String,
        otpCode: String,
        purpose: OtpPurpose,
        recipientName: String
    ): Result<String> {
        return try {
            val payload = buildResendPayload(cfg.fromEmail, toEmail, otpCode, purpose, recipientName)
            val request = Request.Builder()
                .url("https://api.resend.com/emails")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Authorization", "Bearer ${cfg.resendApiKey}")
                .addHeader("Content-Type", "application/json")
                // Mandatory User-Agent for Resend API to avoid HTTP 403 rejection
                .addHeader("User-Agent", "LereonStudio-Android/2.0")
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val msg = try {
                    JSONObject(body).optString("message").ifBlank { "HTTP ${response.code}" }
                } catch (_: Exception) {
                    "Resend HTTP ${response.code}"
                }
                return Result.failure(RuntimeException("Lereon OTP delivery error: ${SecurityEngine.redactSecrets(msg)}"))
            }
            Result.success("Lereon Studio sent a 6-digit verification code to $toEmail via Resend.")
        } catch (e: Exception) {
            Result.failure(RuntimeException("Could not deliver Lereon OTP email: ${SecurityEngine.redactSecrets(e.message ?: "network error")}"))
        }
    }

    private fun sendViaEmailJs(
        cfg: ResolvedMailerConfig,
        toEmail: String,
        otpCode: String,
        purpose: OtpPurpose,
        recipientName: String
    ): Result<String> {
        return try {
            val payload = buildEmailJsPayload(
                serviceId = cfg.emailJsServiceId,
                templateId = cfg.emailJsTemplateId,
                publicKey = cfg.emailJsPublicKey,
                toEmail = toEmail,
                otpCode = otpCode,
                purpose = purpose,
                recipientName = recipientName
            )
            val request = Request.Builder()
                .url("https://api.emailjs.com/api/v1.0/email/send")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Content-Type", "application/json")
                .addHeader("Origin", "https://lereontech.netlify.app")
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return Result.failure(RuntimeException("EmailJS delivery failed (HTTP ${response.code}): ${SecurityEngine.redactSecrets(body.take(180))}"))
            }
            Result.success("Lereon Studio sent a 6-digit verification code to $toEmail via EmailJS.")
        } catch (e: Exception) {
            Result.failure(RuntimeException("Could not deliver Lereon OTP email: ${SecurityEngine.redactSecrets(e.message ?: "network error")}"))
        }
    }
}
