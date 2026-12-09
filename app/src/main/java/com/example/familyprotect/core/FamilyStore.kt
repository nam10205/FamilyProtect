package com.example.familyprotect.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class FamilyContact(
    val name: String,
    val phone: String,
    val relation: String,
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

    val deviceId: String
        get() = synchronized(lock) { data.deviceId }

    var pairCode: String?
        get() = synchronized(lock) { data.pairCode }
        set(value) = synchronized(lock) {
            data = data.copy(pairCode = value)
            save()
        }

    var paired: Boolean
        get() = synchronized(lock) { data.paired }
        set(value) = synchronized(lock) {
            data = data.copy(paired = value)
            _paired.value = value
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
            val cleanOwnerName = loaded.ownerName.trim()
            data = loaded.copy(
                contacts = normalizedContacts,
                deviceId = fixedDeviceId,
                ownerName = cleanOwnerName,
            )
            publishContacts(normalizedContacts)
            _paired.value = data.paired
            _ownerName.value = data.ownerName
            if (parsed == null || parsed.deviceId.isBlank()) {
                save()
            }
        }
    }

    fun setContacts(list: List<FamilyContact>) {
        synchronized(lock) {
            val normalized = normalizeContacts(list)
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

    private fun readFromFile(target: File): StoreData? {
        if (!target.exists() || target.length() == 0L) return null
        return runCatching {
            json.decodeFromString<StoreData>(target.readText())
        }.getOrNull()
    }

    private fun normalizeContacts(list: List<FamilyContact>): List<FamilyContact> =
        list.map { it.copy(phone = Phones.normalize(it.phone)) }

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
