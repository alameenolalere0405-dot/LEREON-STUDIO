package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class CommandSupportLevel {
    IDE_BUILTIN,
    ANDROID_SUPPORTED,
    UNSUPPORTED_DESKTOP_TOOL
}

data class CommandClassification(
    val command: String,
    val level: CommandSupportLevel,
    val note: String = ""
)

object SecurityEngine {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "lereon_studio_vault_v1"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val ENC_PREFIX = "enc_v1:"
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128

    private val secretPatterns = listOf(
        Regex("""(ghp_[A-Za-z0-9_]{12,})"""),
        Regex("""(github_pat_[A-Za-z0-9_]{16,})"""),
        Regex("""(gsk_[A-Za-z0-9_]{16,})"""),
        Regex("""(sk-[A-Za-z0-9\-_]{16,})"""),
        Regex("""(xai-[A-Za-z0-9\-_]{16,})"""),
        Regex("""(AIza[0-9A-Za-z\-_]{20,})"""),
        Regex("""(Bearer\s+[A-Za-z0-9\-._~+/]+=*)""", RegexOption.IGNORE_CASE)
    )

    private val unsupportedDesktopTools = mapOf(
        "docker" to "Docker containers require a Linux/desktop kernel daemon not available to unprivileged Android apps.",
        "sudo" to "Root elevation (sudo) is blocked in Lereon Studio's sandboxed execution environment.",
        "su" to "Privileged user switching (su) is restricted for app security.",
        "apt" to "Debian/Ubuntu apt package manager is unavailable on Android.",
        "apt-get" to "Debian/Ubuntu apt-get is unavailable on Android.",
        "brew" to "Homebrew is a macOS/Linux desktop tool unavailable on Android.",
        "xcodebuild" to "Xcode builds require macOS.",
        "rustc" to "Rust compiler toolchain is not bundled in Android runtime.",
        "cargo" to "Cargo toolchain is not bundled in Android runtime.",
        "mvn" to "Apache Maven requires a full desktop JDK environment.",
        "gradle" to "Full Android Gradle builds require desktop JDK/SDK tooling; use IDE Deployment/Export for portable bundles.",
        "npx" to "Node.js / npx binaries are not natively present unless installed in a custom environment; use Live Preview for web apps."
    )

    private fun getOrCreateKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (_: Exception) {
            // Fallback when running under JVM Robolectric tests without AndroidKeyStore daemon
            null
        }
    }

    fun encryptSecret(plainText: String): String {
        val clean = plainText.trim()
        if (clean.isEmpty()) return ""
        if (clean.startsWith(ENC_PREFIX)) return clean
        val key = getOrCreateKey() ?: return clean
        return try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            ENC_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            clean
        }
    }

    fun decryptSecret(stored: String): String {
        if (stored.isBlank()) return ""
        if (!stored.startsWith(ENC_PREFIX)) return stored
        val key = getOrCreateKey() ?: return ""
        return try {
            val payload = Base64.decode(stored.removePrefix(ENC_PREFIX), Base64.NO_WRAP)
            if (payload.size <= GCM_IV_LENGTH) return ""
            val iv = payload.copyOfRange(0, GCM_IV_LENGTH)
            val cipherBytes = payload.copyOfRange(GCM_IV_LENGTH, payload.size)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun redactSecrets(text: String): String {
        var result = text
        for (pattern in secretPatterns) {
            result = pattern.replace(result) { match ->
                val raw = match.value
                if (raw.startsWith("Bearer ", ignoreCase = true)) {
                    "Bearer [REDACTED]"
                } else {
                    val prefix = raw.take(4)
                    "$prefix***[REDACTED]"
                }
            }
        }
        return result
    }

    fun detectSecretLeaks(content: String): List<Pair<Int, String>> {
        val findings = mutableListOf<Pair<Int, String>>()
        content.lines().forEachIndexed { idx, line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("//") || trimmed.startsWith("#")) return@forEachIndexed
            for (pattern in secretPatterns) {
                if (pattern.containsMatchIn(line)) {
                    findings.add((idx + 1) to "Potential exposed credential/token detected (use Android Keystore / BuildConfig)")
                    break
                }
            }
        }
        return findings
    }

    fun isSafeRelativePath(path: String): Boolean {
        val clean = path.trim()
        if (clean.isEmpty() || clean.length > 500) return false
        if (clean.contains('\u0000')) return false
        if (clean.startsWith("/") || clean.startsWith("\\")) return false
        val segments = clean.replace("\\", "/").split("/")
        return segments.none { it == ".." || it == "." }
    }

    fun classifyTerminalCommand(rawCommand: String): CommandClassification {
        val cmd = rawCommand.trim()
        val head = cmd.split(Regex("""\s+""")).firstOrNull()?.lowercase().orEmpty()
        val ideBuiltins = setOf(
            "help", "clear", "cd", "open", "ai", "git", "sync", "pull", "history", "export", "env", "unset",
            "python", "python3", "py", "node", "js", "ts", "sql", "sqlite", "kotlin", "kt", "java",
            "run", "test", "format", "pip"
        )
        if (head in ideBuiltins) {
            return CommandClassification(cmd, CommandSupportLevel.IDE_BUILTIN)
        }
        val unsupportedReason = unsupportedDesktopTools[head]
        if (unsupportedReason != null) {
            return CommandClassification(cmd, CommandSupportLevel.UNSUPPORTED_DESKTOP_TOOL, unsupportedReason)
        }
        if (cmd.contains("rm -rf /") || cmd.contains(":(){ :|:& };:")) {
            return CommandClassification(
                cmd,
                CommandSupportLevel.UNSUPPORTED_DESKTOP_TOOL,
                "Blocked unsafe destructive shell pattern outside project workspace."
            )
        }
        return CommandClassification(cmd, CommandSupportLevel.ANDROID_SUPPORTED)
    }

    fun isKeystoreActive(): Boolean = getOrCreateKey() != null
}
