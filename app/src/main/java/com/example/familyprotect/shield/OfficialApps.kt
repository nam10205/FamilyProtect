package com.example.familyprotect.shield

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

@Serializable
data class OfficialApp(
    val name: String,
    val aliases: List<String> = emptyList(),
    val pkgs: List<String> = emptyList(),
    val certs: List<String> = emptyList(),
)

/**
 * Loads official app identities and known malicious signing certificates from bundled assets.
 */
object OfficialApps {
    private const val ASSET_OFFICIAL_APPS = "shield/official_apps.json"
    private const val ASSET_BAD_CERTS = "shield/bad_certs.txt"
    private val jsonFormat = Json { ignoreUnknownKeys = true }

    fun normalizeCert(cert: String): String =
        cert.replace(":", "").trim().lowercase(Locale.ROOT)

    fun parse(json: String): List<OfficialApp> =
        jsonFormat.decodeFromString(json)

    fun parseCerts(text: String): Set<String> =
        text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith('#') }
            .map(::normalizeCert)
            .filter { it.isNotEmpty() }
            .toSet()

    fun load(ctx: Context): Pair<List<OfficialApp>, Set<String>> {
        val apps = runCatching {
            ctx.assets.open(ASSET_OFFICIAL_APPS).bufferedReader().use { parse(it.readText()) }
        }.getOrDefault(emptyList())
        val badCerts = runCatching {
            ctx.assets.open(ASSET_BAD_CERTS).bufferedReader().use { parseCerts(it.readText()) }
        }.getOrDefault(emptySet())
        return apps to badCerts
    }
}
