package com.example.familyprotect.shield

import android.content.Context
import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.BlocklistDelta
import com.example.familyprotect.core.Phones
import com.example.familyprotect.core.Risk
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe blocklist of scam domains and phone numbers backed by bundled assets and server deltas.
 */
class BlocklistImpl(
    domains: Sequence<String>,
    phones: Sequence<String>,
    private val rules: RuleEngine?,
    initialVersion: Int = 0,
    private val deltaFile: File? = null,
) : Blocklist {

    private val blockedDomains: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val blockedPhones: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val deltaLock = Any()
    private val addedFromDelta = linkedSetOf<String>()
    private val removedFromDelta = linkedSetOf<String>()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var currentVersion: Int = initialVersion

    override val version: Int
        get() = currentVersion

    init {
        domains
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { Domains.normalize(it) }
            .filter { it.isNotEmpty() }
            .forEach { blockedDomains.add(it) }

        phones
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { Phones.normalize(it) }
            .filter { it.isNotEmpty() }
            .forEach { blockedPhones.add(it) }

        loadSavedDelta()
    }

    override fun isBlocked(domain: String): Boolean =
        Domains.matches(domain, blockedDomains)

    override fun isPhoneBlocked(phone: String): Boolean {
        val normalized = Phones.normalize(phone)
        return normalized.isNotEmpty() && normalized in blockedPhones
    }

    override fun apply(delta: BlocklistDelta) {
        synchronized(deltaLock) {
            if (delta.version <= currentVersion) return
            applyDeltaInMemory(delta)
            persistDelta()
        }
    }

    override fun check(text: String): Risk = check(text) { false }

    fun check(text: String, extraBlocked: (String) -> Boolean): Risk =
        rules?.score(text) { domain -> isBlocked(domain) || extraBlocked(domain) }
            ?: Risk(0, emptyList(), emptyList())

    private fun applyDeltaInMemory(delta: BlocklistDelta) {
        delta.add.asSequence()
            .map { Domains.normalize(it) }
            .filter { it.isNotEmpty() }
            .forEach { domain ->
                blockedDomains.add(domain)
                removedFromDelta.remove(domain)
                addedFromDelta.add(domain)
            }
        delta.remove.asSequence()
            .map { Domains.normalize(it) }
            .filter { it.isNotEmpty() }
            .forEach { domain ->
                blockedDomains.remove(domain)
                addedFromDelta.remove(domain)
                removedFromDelta.add(domain)
            }
        currentVersion = delta.version
    }

    private fun loadSavedDelta() {
        val file = deltaFile ?: return
        if (!file.exists()) return
        runCatching {
            val saved = json.decodeFromString<BlocklistDelta>(file.readText())
            if (saved.version > currentVersion) {
                applyDeltaInMemory(saved)
            }
        }
    }

    private fun persistDelta() {
        val file = deltaFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val snapshot = BlocklistDelta(
                version = currentVersion,
                add = addedFromDelta.toList(),
                remove = removedFromDelta.toList(),
            )
            file.writeText(json.encodeToString(snapshot))
        }
    }

    companion object {
        private const val ASSET_BLOCKLIST = "shield/blocklist.txt"
        private const val ASSET_PHONES = "shield/phones.txt"
        private const val ASSET_RULES = "shield/rules_vn.json"
        private const val DELTA_FILE = "shield_delta.json"

        fun load(ctx: Context): BlocklistImpl {
            val domains = readAssetLines(ctx, ASSET_BLOCKLIST)
            val phones = readAssetLines(ctx, ASSET_PHONES)
            val rules = runCatching {
                ctx.assets.open(ASSET_RULES).bufferedReader().use { RuleEngine(it.readText()) }
            }.getOrNull()
            return BlocklistImpl(
                domains = domains.asSequence(),
                phones = phones.asSequence(),
                rules = rules,
                deltaFile = File(ctx.filesDir, DELTA_FILE),
            )
        }

        private fun readAssetLines(ctx: Context, path: String): List<String> =
            runCatching {
                ctx.assets.open(path).bufferedReader().useLines { it.toList() }
            }.getOrDefault(emptyList())
    }
}
