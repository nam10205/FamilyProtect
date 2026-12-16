package com.example.familyprotect.shield

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.UrlVerdict
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

enum class QrLevel { NEUTRAL, WARN, DANGER }

sealed interface QrVerdict {
    val level: QrLevel
    val reasons: List<String>

    data class Link(
        val url: String,
        val domain: String,
        override val level: QrLevel,
        override val reasons: List<String>,
    ) : QrVerdict

    data class Transfer(
        val bin: String,
        val bank: String?,
        val account: String?,
        val amount: String?,
        override val level: QrLevel,
        override val reasons: List<String>,
    ) : QrVerdict

    data class ZaloLogin(val url: String) : QrVerdict {
        override val level: QrLevel get() = QrLevel.DANGER
        override val reasons: List<String> get() = emptyList()
    }

    data class ZaloGroup(val url: String) : QrVerdict {
        override val level: QrLevel get() = QrLevel.WARN
        override val reasons: List<String> get() = emptyList()
    }

    data class Text(val text: String) : QrVerdict {
        override val level: QrLevel get() = QrLevel.NEUTRAL
        override val reasons: List<String> get() = emptyList()
    }
}

/**
 * Classifies scanned QR payloads into bank transfers, Zalo login/group links, web links, or plain text.
 */
object QrClassifier {
    private const val EMV_QR_PREFIX = "000201"
    private const val VIETQR_AID = "A000000727"
    private const val RISK_THRESHOLD = 60
    private val ZALO_DOMAINS = setOf("zalo.me", "zaloapp.com", "zalo.vn")
    private val jsonFormat = Json { ignoreUnknownKeys = true }

    fun parseBanks(json: String): Map<String, String> =
        jsonFormat.decodeFromString(json)

    fun parseAccounts(text: String): Set<String> =
        text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith('#') }
            .toSet()

    suspend fun classify(
        raw: String,
        blocklist: Blocklist,
        checkUrl: suspend (String) -> UrlVerdict,
        banks: Map<String, String>,
        badAccounts: Set<String>,
    ): QrVerdict {
        val trimmed = raw.trim()
        if (trimmed.startsWith(EMV_QR_PREFIX)) {
            return classifyTransfer(trimmed, banks, badAccounts)
        }

        val domain = extractUrlDomain(trimmed)
        if (domain != null) {
            return classifyUrl(trimmed, domain, blocklist, checkUrl)
        }

        return QrVerdict.Text(trimmed)
    }

    private fun classifyTransfer(
        payload: String,
        banks: Map<String, String>,
        badAccounts: Set<String>,
    ): QrVerdict.Transfer {
        val fields = EmvQr.parse(payload)
        val crcValid = EmvQr.crcOk(payload)
        if (fields == null) {
            return QrVerdict.Transfer(
                bin = "",
                bank = null,
                account = null,
                amount = null,
                level = QrLevel.WARN,
                reasons = listOf("mã bị sửa hoặc hỏng"),
            )
        }

        val amount = fields["54"]?.takeIf { it.isNotEmpty() }
        var malformedNested = false
        var bin = ""
        var account: String? = null

        val raw38 = fields["38"]
        if (raw38 != null) {
            val tag38 = EmvQr.parse(raw38)
            if (tag38 == null) {
                malformedNested = true
            } else if (tag38["00"].equals(VIETQR_AID, ignoreCase = true)) {
                val rawBeneficiary = tag38["01"]
                if (rawBeneficiary != null) {
                    val beneficiary = EmvQr.parse(rawBeneficiary)
                    if (beneficiary == null) {
                        malformedNested = true
                    } else {
                        bin = beneficiary["00"].orEmpty()
                        account = beneficiary["01"]?.takeIf { it.isNotEmpty() }
                    }
                }
            }
        }

        val bank = bin.takeIf { it.isNotEmpty() }?.let { banks[it] }
        if (!crcValid || malformedNested) {
            return QrVerdict.Transfer(
                bin = bin,
                bank = bank,
                account = account,
                amount = amount,
                level = QrLevel.WARN,
                reasons = listOf("mã bị sửa hoặc hỏng"),
            )
        }

        if (account != null && "$bin:$account" in badAccounts) {
            return QrVerdict.Transfer(
                bin = bin,
                bank = bank,
                account = account,
                amount = amount,
                level = QrLevel.DANGER,
                reasons = listOf("tài khoản đã bị báo lừa đảo"),
            )
        }

        return QrVerdict.Transfer(
            bin = bin,
            bank = bank,
            account = account,
            amount = amount,
            level = QrLevel.NEUTRAL,
            reasons = emptyList(),
        )
    }

    private suspend fun classifyUrl(
        url: String,
        domain: String,
        blocklist: Blocklist,
        checkUrl: suspend (String) -> UrlVerdict,
    ): QrVerdict {
        if (Domains.matches(domain, ZALO_DOMAINS)) {
            val path = extractPath(url)
            return if (path.startsWith("/g/")) {
                QrVerdict.ZaloGroup(url)
            } else {
                QrVerdict.ZaloLogin(url)
            }
        }

        if (blocklist.isBlocked(domain) || isCheckUrlBlocked(url, checkUrl)) {
            return QrVerdict.Link(
                url = url,
                domain = domain,
                level = QrLevel.DANGER,
                reasons = listOf("trang nằm trong danh sách lừa đảo"),
            )
        }

        val risk = blocklist.check(url)
        if (risk.score >= RISK_THRESHOLD) {
            return QrVerdict.Link(
                url = url,
                domain = domain,
                level = QrLevel.DANGER,
                reasons = risk.matched,
            )
        }

        return QrVerdict.Link(
            url = url,
            domain = domain,
            level = QrLevel.NEUTRAL,
            reasons = emptyList(),
        )
    }

    private suspend fun isCheckUrlBlocked(
        url: String,
        checkUrl: suspend (String) -> UrlVerdict,
    ): Boolean = try {
        checkUrl(url).blocked
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        false
    }

    private fun extractUrlDomain(input: String): String? {
        Domains.fromUrl(input)?.let { return it }
        val hasHttpScheme = input.startsWith("http://", ignoreCase = true) ||
            input.startsWith("https://", ignoreCase = true)
        if (!hasHttpScheme || input.any { it.isWhitespace() }) return null
        val authority = input.substringAfter("://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        val host = Domains.normalize(authority.substringAfterLast('@').substringBefore(':'))
        return host.takeIf { it.isNotEmpty() }
    }

    private fun extractPath(url: String): String {
        val withoutScheme = if ("://" in url) url.substringAfter("://") else url
        val pathStart = withoutScheme.substringBefore('?').substringBefore('#')
        val slash = pathStart.indexOf('/')
        return if (slash >= 0) pathStart.substring(slash) else ""
    }
}
