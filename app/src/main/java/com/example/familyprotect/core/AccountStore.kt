package com.example.familyprotect.core

import android.content.Context
import com.example.familyprotect.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.random.Random

@Serializable
enum class UsageFocus {
    SELF,
    FAMILY_SUPPORT,
    BOTH,
}

@Serializable
enum class AuthStatus {
    SIGNED_OUT,
    SIGNED_IN,
    FAILED,
}

@Serializable
enum class AuthMethod {
    NONE,
    PHONE_OTP,
    GOOGLE,
    DEVICE_KEY,
}

@Serializable
enum class FontScaleTier(val multiplier: Float) {
    NORMAL(1.0f),
    LARGE(1.12f),
    EXTRA_LARGE(1.24f),
}

@Serializable
data class AccountProfile(
    val authStatus: AuthStatus = AuthStatus.SIGNED_OUT,
    val authMethod: AuthMethod = AuthMethod.NONE,
    val verifiedIdentifier: String = "",
    val verifiedAt: Long? = null,
    val usageFocus: UsageFocus = UsageFocus.SELF,
    val fontScale: FontScaleTier = FontScaleTier.NORMAL,
    val readAloudAuto: Boolean = false,
    val aiAssistEnabled: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val lastError: String? = null,
)

data class OtpIssueResult(
    val ok: Boolean,
    val normalizedPhone: String = "",
    val devPreviewCode: String? = null,
    val errorReason: String? = null,
)

/** Masks a normalized phone number for safe identity display (e.g. 0912345678 -> 0912 ••• 678). */
fun maskPhoneIdentifier(phone: String): String {
    val digits = Phones.normalize(phone)
    if (digits.length < 7) return digits
    val head = digits.take(4)
    val tail = digits.takeLast(3)
    return "$head ••• $tail"
}

/**
 * Stores local profile preferences (usage focus, typography size, read-aloud) separately
 * from verified account credentials so core anti-scam protections always work offline & signed-out.
 */
object AccountStore {
    private const val OTP_TTL_MS = 5 * 60_000L

    private data class PendingOtp(
        val normalizedPhone: String,
        val code: String,
        val expiresAt: Long,
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()

    private var file: File? = null
    private var clock: () -> Long = System::currentTimeMillis
    private var otpGenerator: () -> String = { Random.nextInt(100_000, 1_000_000).toString() }
    private var data: AccountProfile = AccountProfile()
    private var pendingOtp: PendingOtp? = null

    private val _profile = MutableStateFlow(AccountProfile())
    val profileFlow: StateFlow<AccountProfile> = _profile.asStateFlow()

    private val _fontScale = MutableStateFlow(FontScaleTier.NORMAL)
    val fontScaleFlow: StateFlow<FontScaleTier> = _fontScale.asStateFlow()

    private val _usageFocus = MutableStateFlow(UsageFocus.SELF)
    val usageFocusFlow: StateFlow<UsageFocus> = _usageFocus.asStateFlow()

    private val _authStatus = MutableStateFlow(AuthStatus.SIGNED_OUT)
    val authStatusFlow: StateFlow<AuthStatus> = _authStatus.asStateFlow()

    private val _readAloudAuto = MutableStateFlow(false)
    val readAloudAutoFlow: StateFlow<Boolean> = _readAloudAuto.asStateFlow()

    private val _aiAssistEnabled = MutableStateFlow(false)
    val aiAssistEnabledFlow: StateFlow<Boolean> = _aiAssistEnabled.asStateFlow()

    val profile: AccountProfile
        get() = synchronized(lock) { data }

    fun init(context: Context) {
        init(File(context.filesDir, "account.json"))
    }

    internal fun init(
        file: File,
        clock: () -> Long = System::currentTimeMillis,
        otpGenerator: () -> String = { Random.nextInt(100_000, 1_000_000).toString() },
    ) {
        synchronized(lock) {
            this.file = file
            this.clock = clock
            this.otpGenerator = otpGenerator
            this.pendingOtp = null
            val parsed = readFromFile(file)
            data = parsed ?: AccountProfile()
            publish()
            if (parsed == null) save()
        }
    }

    fun setUsageFocus(focus: UsageFocus) {
        synchronized(lock) {
            data = data.copy(usageFocus = focus)
            publish()
            save()
        }
    }

    fun setFontScale(tier: FontScaleTier) {
        synchronized(lock) {
            data = data.copy(fontScale = tier)
            publish()
            save()
        }
    }

    fun setReadAloudAuto(enabled: Boolean) {
        synchronized(lock) {
            data = data.copy(readAloudAuto = enabled)
            publish()
            save()
        }
    }

    fun setAiAssistEnabled(enabled: Boolean) {
        synchronized(lock) {
            data = data.copy(aiAssistEnabled = enabled)
            publish()
            save()
        }
    }

    fun markOnboardingCompleted() {
        synchronized(lock) {
            if (data.onboardingCompleted) return
            data = data.copy(onboardingCompleted = true)
            publish()
            save()
        }
    }

    fun requestPhoneOtp(
        rawPhone: String,
        allowSimulatedOtp: Boolean = BuildConfig.ALLOW_SIMULATED_OTP,
    ): OtpIssueResult {
        if (!allowSimulatedOtp) {
            val err = "REAL_OTP_PROVIDER_REQUIRED"
            failAuth(err)
            return OtpIssueResult(ok = false, errorReason = err)
        }
        val norm = Phones.normalize(rawPhone.trim())
        val digitCount = norm.count { it.isDigit() }
        if (digitCount !in 9..11) {
            val err = "INVALID_PHONE"
            failAuth(err)
            return OtpIssueResult(ok = false, normalizedPhone = norm, errorReason = err)
        }
        return synchronized(lock) {
            val code = otpGenerator()
            val now = clock()
            pendingOtp = PendingOtp(normalizedPhone = norm, code = code, expiresAt = now + OTP_TTL_MS)
            if (data.authStatus == AuthStatus.FAILED) {
                data = data.copy(authStatus = AuthStatus.SIGNED_OUT, lastError = null)
                publish()
                save()
            }
            OtpIssueResult(ok = true, normalizedPhone = norm, devPreviewCode = code)
        }
    }

    fun verifyPhoneOtp(code: String): Boolean {
        val clean = code.trim()
        synchronized(lock) {
            val pending = pendingOtp
            if (pending == null) {
                data = data.copy(authStatus = AuthStatus.FAILED, lastError = "OTP_NOT_REQUESTED")
                publish()
                save()
                return false
            }
            val now = clock()
            if (now > pending.expiresAt) {
                pendingOtp = null
                data = data.copy(authStatus = AuthStatus.FAILED, lastError = "OTP_EXPIRED")
                publish()
                save()
                return false
            }
            if (clean != pending.code) {
                data = data.copy(authStatus = AuthStatus.FAILED, lastError = "OTP_MISMATCH")
                publish()
                save()
                return false
            }
            pendingOtp = null
            data = data.copy(
                authStatus = AuthStatus.SIGNED_IN,
                authMethod = AuthMethod.PHONE_OTP,
                verifiedIdentifier = maskPhoneIdentifier(pending.normalizedPhone),
                verifiedAt = now,
                lastError = null,
            )
            publish()
            save()
            return true
        }
    }

    fun signInWithDeviceKey(
        deviceId: String,
        tokenVersion: Int,
        verifiedAtMs: Long = clock(),
    ) {
        synchronized(lock) {
            val shortTag = deviceId.trim().takeLast(6).uppercase().ifEmpty { "DEVICE" }
            pendingOtp = null
            data = data.copy(
                authStatus = AuthStatus.SIGNED_IN,
                authMethod = AuthMethod.DEVICE_KEY,
                verifiedIdentifier = "Key #$shortTag · v$tokenVersion",
                verifiedAt = verifiedAtMs,
                lastError = null,
            )
            publish()
            save()
        }
    }

    fun failAuth(reason: String) {
        synchronized(lock) {
            data = data.copy(authStatus = AuthStatus.FAILED, lastError = reason.trim())
            publish()
            save()
        }
    }

    fun clearAuthError() {
        synchronized(lock) {
            if (data.authStatus == AuthStatus.FAILED || data.lastError != null) {
                data = data.copy(
                    authStatus = if (data.verifiedAt != null && data.authMethod != AuthMethod.NONE) AuthStatus.SIGNED_IN else AuthStatus.SIGNED_OUT,
                    lastError = null,
                )
                publish()
                save()
            }
        }
    }

    /**
     * Signs out verified identity while preserving local contacts, display name, and on-device shields.
     */
    fun signOut() {
        synchronized(lock) {
            pendingOtp = null
            data = data.copy(
                authStatus = AuthStatus.SIGNED_OUT,
                authMethod = AuthMethod.NONE,
                verifiedIdentifier = "",
                verifiedAt = null,
                lastError = null,
            )
            publish()
            save()
        }
    }

    /**
     * Removes account binding and optionally clears local check/alert history without disabling local protection.
     */
    fun deleteAccount(clearLocalHistory: Boolean = false) {
        signOut()
        if (clearLocalHistory) {
            SupportRequestStore.clearAll()
            EventBus.clearAll()
        }
    }

    private fun publish() {
        _profile.value = data
        _fontScale.value = data.fontScale
        _usageFocus.value = data.usageFocus
        _authStatus.value = data.authStatus
        _readAloudAuto.value = data.readAloudAuto
        _aiAssistEnabled.value = data.aiAssistEnabled
    }

    private fun readFromFile(target: File): AccountProfile? {
        if (!target.exists() || target.length() == 0L) return null
        return runCatching {
            json.decodeFromString<AccountProfile>(target.readText())
        }.getOrNull()
    }

    private fun save() {
        val target = file ?: return
        runCatching {
            target.parentFile?.mkdirs()
            val encoded = json.encodeToString(data)
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(encoded)
            if (!tmp.renameTo(target)) {
                target.writeText(encoded)
                tmp.delete()
            }
        }
    }
}
