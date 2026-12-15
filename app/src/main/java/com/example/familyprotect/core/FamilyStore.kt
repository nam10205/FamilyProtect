package com.example.familyprotect.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.SecureRandom
import java.util.UUID

@Serializable
data class FamilyContact(
    val name: String,
    val phone: String,
    val relation: String,
    val id: String = UUID.randomUUID().toString(),
    val version: Long = 1L,
)

object FamilyStore {
    private const val BLOCK_DURATION_MS = 24L * 60 * 60 * 1000

    @Serializable
    private data class StoreData(
        val contacts: List<FamilyContact> = emptyList(),
        val tempBlocks: Map<String, Long> = emptyMap(),
        val deviceId: String = UUID.randomUUID().toString(),
        val pairCode: String? = null,
        val paired: Boolean = false,
        val comboMinSeconds: Int = 300,
        val ownerName: String = "",
        val secretQuestion: String = "",
        val secretQuestionEncrypted: String = "",
        val childName: String = "",
        val linkedContactPhone: String = "",
        val connectionRevoked: Boolean = false,
        val shareAlertsEnabled: Boolean = true,
        val shareHelpRequestsEnabled: Boolean = true,
        val consentVersion: Long = 0L,
        val consentSyncPending: Boolean = false,
        val pendingServerRevoke: Boolean = false,
        val deviceSecret: String = "",
        val authToken: String = "",
        val authTokenExpiresAt: Long = 0L,
        val activeLinks: List<SupporterLinkDto> = emptyList(),
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()

    private var file: File? = null
    private var clock: () -> Long = System::currentTimeMillis
    private var data: StoreData = StoreData()

    private val _contacts = MutableStateFlow<List<FamilyContact>>(emptyList())
    val contacts: StateFlow<List<FamilyContact>> = _contacts.asStateFlow()

    private val _whitelist = MutableStateFlow<Set<String>>(emptySet())
    val whitelist: StateFlow<Set<String>> = _whitelist.asStateFlow()

    private val _paired = MutableStateFlow(false)
    val pairedFlow: StateFlow<Boolean> = _paired.asStateFlow()

    private val _ownerName = MutableStateFlow("")
    val ownerNameFlow: StateFlow<String> = _ownerName.asStateFlow()

    private val _secretQuestion = MutableStateFlow("")
    val secretQuestionFlow: StateFlow<String> = _secretQuestion.asStateFlow()

    private val _childName = MutableStateFlow("")
    val childNameFlow: StateFlow<String> = _childName.asStateFlow()

    private val _pairCode = MutableStateFlow<String?>(null)
    val pairCodeFlow: StateFlow<String?> = _pairCode.asStateFlow()

    private val _linkedContactPhone = MutableStateFlow("")
    val linkedContactPhoneFlow: StateFlow<String> = _linkedContactPhone.asStateFlow()

    private val _connectionRevoked = MutableStateFlow(false)
    val connectionRevokedFlow: StateFlow<Boolean> = _connectionRevoked.asStateFlow()

    private val _shareAlertsEnabled = MutableStateFlow(true)
    val shareAlertsEnabledFlow: StateFlow<Boolean> = _shareAlertsEnabled.asStateFlow()

    private val _shareHelpRequestsEnabled = MutableStateFlow(true)
    val shareHelpRequestsEnabledFlow: StateFlow<Boolean> = _shareHelpRequestsEnabled.asStateFlow()

    private val _consentVersion = MutableStateFlow(0L)
    val consentVersionFlow: StateFlow<Long> = _consentVersion.asStateFlow()

    private val _consentSyncPending = MutableStateFlow(false)
    val consentSyncPendingFlow: StateFlow<Boolean> = _consentSyncPending.asStateFlow()

    private val _pendingServerRevoke = MutableStateFlow(false)
    val pendingServerRevokeFlow: StateFlow<Boolean> = _pendingServerRevoke.asStateFlow()

    private val _activeLinks = MutableStateFlow<List<SupporterLinkDto>>(emptyList())
    val activeLinksFlow: StateFlow<List<SupporterLinkDto>> = _activeLinks.asStateFlow()

    val deviceId: String
        get() = synchronized(lock) { data.deviceId }

    val deviceSecret: String
        get() = synchronized(lock) { data.deviceSecret }

    val authToken: String
        get() = synchronized(lock) { data.authToken }

    val authTokenExpiresAt: Long
        get() = synchronized(lock) { data.authTokenExpiresAt }

    val activeLinks: List<SupporterLinkDto>
        get() = synchronized(lock) { data.activeLinks }

    val consentVersion: Long
        get() = synchronized(lock) { data.consentVersion }

    val consentSyncPending: Boolean
        get() = synchronized(lock) { data.consentSyncPending }

    val connectionRevoked: Boolean
        get() = synchronized(lock) { data.connectionRevoked }

    val pendingServerRevoke: Boolean
        get() = synchronized(lock) { data.pendingServerRevoke }

    var pairCode: String?
        get() = synchronized(lock) { data.pairCode }
        set(value) = synchronized(lock) {
            data = data.copy(pairCode = value)
            _pairCode.value = value
            save()
        }

    var paired: Boolean
        get() = synchronized(lock) { data.paired }
        set(value) = synchronized(lock) {
            data = if (value) {
                data.copy(paired = true, connectionRevoked = false, pendingServerRevoke = false)
            } else {
                data.copy(paired = false)
            }
            _paired.value = data.paired
            _connectionRevoked.value = data.connectionRevoked
            _pendingServerRevoke.value = data.pendingServerRevoke
            save()
        }

    var comboMinSeconds: Int
        get() = synchronized(lock) { data.comboMinSeconds }
        set(value) = synchronized(lock) {
            data = data.copy(comboMinSeconds = value)
            save()
        }

    var ownerName: String
        get() = synchronized(lock) { data.ownerName }
        set(value) = synchronized(lock) {
            val clean = value.trim()
            data = data.copy(ownerName = clean)
            _ownerName.value = clean
            save()
        }

    var secretQuestion: String
        get() = synchronized(lock) {
            when {
                data.secretQuestionEncrypted.isNotBlank() ->
                    LocalSecretVault.decrypt(data.secretQuestionEncrypted, data.deviceSecret)
                else -> data.secretQuestion
            }
        }
        set(value) = synchronized(lock) {
            val clean = value.trim()
            val encrypted = if (clean.isBlank()) "" else LocalSecretVault.encrypt(clean, data.deviceSecret)
            data = data.copy(secretQuestion = "", secretQuestionEncrypted = encrypted)
            _secretQuestion.value = clean
            save()
        }

    var childName: String
        get() = synchronized(lock) { data.childName }
        set(value) = synchronized(lock) {
            val clean = value.trim()
            data = data.copy(childName = clean)
            _childName.value = clean
            save()
        }

    var linkedContactPhone: String
        get() = synchronized(lock) { data.linkedContactPhone }
        set(value) = synchronized(lock) {
            val clean = Phones.normalize(value)
            data = data.copy(linkedContactPhone = clean)
            _linkedContactPhone.value = clean
            save()
        }

    var shareAlertsEnabled: Boolean
        get() = synchronized(lock) { data.shareAlertsEnabled }
        set(value) {
            synchronized(lock) {
                val changed = data.shareAlertsEnabled != value
                val nextCv = if (changed) data.consentVersion + 1L else data.consentVersion
                val pending = data.consentSyncPending || (changed && data.paired)
                data = data.copy(
                    shareAlertsEnabled = value,
                    consentVersion = nextCv,
                    consentSyncPending = pending,
                )
                _shareAlertsEnabled.value = value
                _consentVersion.value = nextCv
                _consentSyncPending.value = pending
                save()
            }
            if (!value) AlertSender.clearQueue()
        }

    var shareHelpRequestsEnabled: Boolean
        get() = synchronized(lock) { data.shareHelpRequestsEnabled }
        set(value) {
            synchronized(lock) {
                val changed = data.shareHelpRequestsEnabled != value
                val nextCv = if (changed) data.consentVersion + 1L else data.consentVersion
                val pending = data.consentSyncPending || (changed && data.paired)
                data = data.copy(
                    shareHelpRequestsEnabled = value,
                    consentVersion = nextCv,
                    consentSyncPending = pending,
                )
                _shareHelpRequestsEnabled.value = value
                _consentVersion.value = nextCv
                _consentSyncPending.value = pending
                save()
            }
            if (!value) SupportOutbox.clear()
        }

    fun confirmConsentSynced(serverConsent: ConsentDto) {
        synchronized(lock) {
            if (serverConsent.consentVersion >= data.consentVersion) {
                data = data.copy(
                    shareAlertsEnabled = serverConsent.shareAlertsEnabled,
                    shareHelpRequestsEnabled = serverConsent.shareHelpRequestsEnabled,
                    consentVersion = serverConsent.consentVersion,
                    consentSyncPending = false,
                )
                _shareAlertsEnabled.value = data.shareAlertsEnabled
                _shareHelpRequestsEnabled.value = data.shareHelpRequestsEnabled
                _consentVersion.value = data.consentVersion
                _consentSyncPending.value = false
                save()
            }
        }
    }

    fun unpair() {
        AlertSender.clearQueue()
        synchronized(lock) {
            data = data.copy(
                paired = false,
                pairCode = null,
                childName = "",
                linkedContactPhone = "",
                activeLinks = emptyList(),
                connectionRevoked = true,
                pendingServerRevoke = true,
            )
            _paired.value = false
            _pairCode.value = null
            _childName.value = ""
            _linkedContactPhone.value = ""
            _activeLinks.value = emptyList()
            _connectionRevoked.value = true
            _pendingServerRevoke.value = true
            save()
        }
    }

    fun updateAuthSession(token: String, expiresAtSec: Long) {
        synchronized(lock) {
            data = data.copy(authToken = token.trim(), authTokenExpiresAt = expiresAtSec)
            save()
        }
    }

    fun clearAuthToken() {
        synchronized(lock) {
            data = data.copy(authToken = "", authTokenExpiresAt = 0L)
            save()
        }
    }

    fun applyPairStatus(status: PairStatus) {
        synchronized(lock) {
            val links = status.activeLinks
            val firstChild = status.childName?.trim()?.takeIf { it.isNotEmpty() }
                ?: links.firstOrNull()?.childName.orEmpty()
            data = data.copy(
                paired = status.paired,
                childName = if (status.paired) firstChild else "",
                activeLinks = if (status.paired) links else emptyList(),
                connectionRevoked = if (status.paired) false else data.connectionRevoked,
            )
            _paired.value = data.paired
            _childName.value = data.childName
            _activeLinks.value = data.activeLinks
            _connectionRevoked.value = data.connectionRevoked
            save()
        }
    }

    fun confirmServerRevoked() {
        synchronized(lock) {
            if (!data.pendingServerRevoke) return
            data = data.copy(pendingServerRevoke = false)
            _pendingServerRevoke.value = false
            save()
        }
    }

    suspend fun revokeWithServer(revokeCall: suspend () -> Boolean = Backend::revokePair): Boolean {
        unpair()
        val ok = runCatching { revokeCall() }.getOrDefault(false)
        if (ok) confirmServerRevoked()
        return ok
    }

    fun init(context: Context) {
        init(File(context.filesDir, "family.json"))
    }

    fun init(file: File, clock: () -> Long = System::currentTimeMillis) {
        synchronized(lock) {
            this.file = file
            this.clock = clock
            val parsed = readFromFile(file)
            val loaded = parsed ?: StoreData()
            val normalizedContacts = normalizeContacts(loaded.contacts)
            val fixedDeviceId = loaded.deviceId.ifBlank { UUID.randomUUID().toString() }
            val fixedSecret = loaded.deviceSecret.ifBlank { generateHexSecret() }
            val cleanOwnerName = loaded.ownerName.trim()
            val legacyPlainQuestion = loaded.secretQuestion.trim()
            val cleanSecretQuestion = when {
                loaded.secretQuestionEncrypted.isNotBlank() ->
                    LocalSecretVault.decrypt(loaded.secretQuestionEncrypted, fixedSecret).trim()
                legacyPlainQuestion.isNotBlank() -> legacyPlainQuestion
                else -> ""
            }
            val encryptedSecretQuestion = when {
                cleanSecretQuestion.isBlank() -> ""
                loaded.secretQuestionEncrypted.isNotBlank() &&
                    LocalSecretVault.isEncryptedEnvelope(loaded.secretQuestionEncrypted) ->
                    loaded.secretQuestionEncrypted
                else -> LocalSecretVault.encrypt(cleanSecretQuestion, fixedSecret)
            }
            val cleanChildName = loaded.childName.trim()
            val cleanLinkedPhone = Phones.normalize(loaded.linkedContactPhone)
            data = loaded.copy(
                contacts = normalizedContacts,
                deviceId = fixedDeviceId,
                deviceSecret = fixedSecret,
                ownerName = cleanOwnerName,
                secretQuestion = "",
                secretQuestionEncrypted = encryptedSecretQuestion,
                childName = cleanChildName,
                linkedContactPhone = cleanLinkedPhone,
            )
            publishContacts(normalizedContacts)
            _paired.value = data.paired
            _pairCode.value = data.pairCode
            _ownerName.value = data.ownerName
            _secretQuestion.value = cleanSecretQuestion
            _childName.value = data.childName
            _linkedContactPhone.value = data.linkedContactPhone
            _activeLinks.value = data.activeLinks
            _connectionRevoked.value = data.connectionRevoked
            _shareAlertsEnabled.value = data.shareAlertsEnabled
            _shareHelpRequestsEnabled.value = data.shareHelpRequestsEnabled
            _consentVersion.value = data.consentVersion
            _consentSyncPending.value = data.consentSyncPending
            _pendingServerRevoke.value = data.pendingServerRevoke
            val needsMigration = parsed != null && (
                loaded.contacts.any { it.id.isBlank() } ||
                    loaded.deviceSecret.isBlank() ||
                    loaded.secretQuestion.isNotBlank() ||
                    (cleanSecretQuestion.isNotBlank() && !LocalSecretVault.isEncryptedEnvelope(loaded.secretQuestionEncrypted))
                )
            if (parsed == null || parsed.deviceId.isBlank() || needsMigration) {
                save()
            }
        }
    }

    fun findContactById(id: String): FamilyContact? =
        synchronized(lock) { data.contacts.firstOrNull { it.id == id } }

    fun setContacts(list: List<FamilyContact>) {
        synchronized(lock) {
            val previousById = data.contacts.associateBy { it.id }
            val normalized = normalizeContacts(list).map { c ->
                val prev = previousById[c.id]
                when {
                    prev == null -> c
                    prev.name != c.name || prev.phone != c.phone || prev.relation != c.relation ->
                        c.copy(version = maxOf(prev.version, c.version) + 1L)
                    else -> c.copy(version = maxOf(prev.version, c.version))
                }
            }
            data = data.copy(contacts = normalized)
            publishContacts(normalized)
            save()
        }
    }

    fun isWhitelisted(phone: String): Boolean {
        val norm = Phones.normalize(phone)
        if (norm.isEmpty()) return false
        return norm in _whitelist.value
    }

    fun blockFor24h(phone: String) {
        val norm = Phones.normalize(phone)
        if (norm.isEmpty()) return
        synchronized(lock) {
            val now = clock()
            val active = data.tempBlocks.filterValues { it > now }.toMutableMap()
            active[norm] = now + BLOCK_DURATION_MS
            data = data.copy(tempBlocks = active)
            save()
        }
    }

    fun isTempBlocked(phone: String): Boolean {
        val norm = Phones.normalize(phone)
        if (norm.isEmpty()) return false
        synchronized(lock) {
            val now = clock()
            val until = data.tempBlocks[norm] ?: return false
            if (now < until) return true
            val active = data.tempBlocks.filterValues { it > now }
            data = data.copy(tempBlocks = active)
            save()
            return false
        }
    }

    private fun generateHexSecret(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun readFromFile(target: File): StoreData? {
        if (!target.exists() || target.length() == 0L) return null
        return runCatching {
            json.decodeFromString<StoreData>(target.readText())
        }.getOrNull()
    }

    private fun normalizeContacts(list: List<FamilyContact>): List<FamilyContact> =
        list.map {
            it.copy(
                phone = Phones.normalize(it.phone),
                id = it.id.trim().ifEmpty { UUID.randomUUID().toString() },
            )
        }

    private fun publishContacts(list: List<FamilyContact>) {
        _contacts.value = list
        _whitelist.value = list.map { it.phone }.filter { it.isNotEmpty() }.toSet()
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
