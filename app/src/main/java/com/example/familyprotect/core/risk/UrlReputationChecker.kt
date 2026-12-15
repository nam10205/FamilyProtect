package com.example.familyprotect.core.risk

import com.example.familyprotect.core.Backend
import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.UrlVerdict
import com.example.familyprotect.shield.Domains
import com.example.familyprotect.ui.AnalysisStatus
import com.example.familyprotect.ui.CheckLevel
import com.example.familyprotect.ui.ScamCheckResult
import com.example.familyprotect.ui.checkUrlSafety

/**
 * Hybrid URL reputation evaluator combining immediate on-device inspection ([checkUrlSafety])
 * with server-side redirect expansion & blocklist/reputation verification ([Backend.checkUrl]).
 * Degrades cleanly to local-only evaluation offline and honestly exposes [AnalysisStatus],
 * [ScamCheckResult.checksPerformed], and [ScamCheckResult.checksUnavailable].
 */
object UrlReputationChecker {

    private val KNOWN_SHORTENERS = setOf(
        "bit.ly", "tinyurl.com", "t.co", "rb.gy", "is.gd", "goo.gl", "cutt.ly", "shorturl.at", "s.id",
    )

    suspend fun evaluateUrl(
        rawInput: String,
        blocklist: Blocklist,
        vi: Boolean,
        remoteLookup: suspend (String) -> UrlVerdict? = { Backend.checkUrl(it) },
    ): ScamCheckResult {
        val localInitial = checkUrlSafety(rawInput, blocklist, vi)
        if (localInitial.level == CheckLevel.INSUFFICIENT_INFO || localInitial.level == CheckLevel.ERROR) {
            return localInitial
        }

        val initialUrl = localInitial.extractedUrls.firstOrNull() ?: rawInput.trim()
        val remote = runCatching { remoteLookup(initialUrl) }.getOrNull()
        if (remote == null || !remote.onlineChecked) {
            val offlineSource = if (vi) "Kiểm tra cục bộ (ngoại tuyến)" else "Local URL check (offline)"
            return localInitial.copy(
                sourceTag = offlineSource,
                analysisStatus = AnalysisStatus.PARTIAL,
                checksPerformed = listOf("local_url_syntax", "local_blocklist"),
                checksUnavailable = listOf("online_redirect_expansion", "server_blocklist"),
                analysisSource = "local",
            )
        }

        val finalUrl = remote.finalUrl.ifBlank { initialUrl }
        val localFinal = checkUrlSafety(finalUrl, blocklist, vi)
        val initialDomain = Domains.fromUrl(initialUrl).orEmpty()
        val finalDomain = remote.domain.ifBlank { Domains.fromUrl(finalUrl) ?: "" }
        val redirectDidRun = "redirect_expansion" in remote.checksPerformed ||
            (remote.checksPerformed.isEmpty() && remote.redirectStatus == "ok" && "redirect_expansion" in remote.checkedSources)
        val redirectTimedOutOrBlocked = !redirectDidRun ||
            remote.redirectStatus in setOf("timeout", "error", "blocked_internal", "dns_unavailable", "max_hops") ||
            remote.checksUnavailable.isNotEmpty()
        val unexpandedShortlink = initialDomain in KNOWN_SHORTENERS &&
            (redirectTimedOutOrBlocked || finalDomain == initialDomain)

        val remoteSignals = remote.signals.mapNotNull { translateSignal(it, finalDomain, vi) }
        val apkFromUrl = ".apk" in finalUrl.substringBefore('?').lowercase()
        val mergedReasons = linkedSetOf<String>()
        if (remote.blocked) {
            mergedReasons += if (vi) {
                "Tên miền đích ($finalDomain) thuộc danh sách chặn trên máy chủ"
            } else {
                "Destination domain ($finalDomain) is on the server blocklist"
            }
        }
        if (apkFromUrl) {
            mergedReasons += if (vi) {
                "Đường dẫn đích trỏ trực tiếp tới tệp cài đặt APK"
            } else {
                "Destination URL points directly to an APK installer"
            }
        }
        if (redirectTimedOutOrBlocked) {
            mergedReasons += when (remote.redirectStatus) {
                "timeout" -> if (vi) {
                    "Quá thời gian chờ mở rộng liên kết — chưa xác định được trang đích cuối cùng"
                } else {
                    "Timed out expanding redirects — final destination could not be verified"
                }
                "blocked_internal" -> if (vi) {
                    "Đã chặn chuyển hướng trỏ tới địa chỉ nội bộ bất thường"
                } else {
                    "Blocked suspicious redirect pointing to an internal address"
                }
                else -> if (vi) {
                    "Chưa hoàn tất kiểm tra chuyển hướng trực tuyến"
                } else {
                    "Online redirect expansion did not complete"
                }
            }
        }
        mergedReasons.addAll(remoteSignals)
        if (redirectDidRun && remote.redirectHops > 0 && finalDomain.isNotBlank()) {
            if (initialDomain.isNotEmpty() && initialDomain != finalDomain) {
                mergedReasons += if (vi) {
                    "Chuyển hướng (${remote.redirectHops} bước) từ $initialDomain tới $finalDomain"
                } else {
                    "Redirected (${remote.redirectHops} hops) from $initialDomain to $finalDomain"
                }
            }
        }
        mergedReasons.addAll(localInitial.reasons)
        mergedReasons.addAll(localFinal.reasons)

        val highRiskFromRemote = remote.blocked || remote.riskLevel == "high_risk" || apkFromUrl
        val verifyFromRemote = remote.riskLevel == "needs_verification" || unexpandedShortlink || remote.redirectStatus == "blocked_internal"
        val mergedLevel = when {
            highRiskFromRemote ||
                localInitial.level == CheckLevel.HIGH_RISK ||
                localFinal.level == CheckLevel.HIGH_RISK -> CheckLevel.HIGH_RISK
            verifyFromRemote ||
                localInitial.level == CheckLevel.NEEDS_VERIFICATION ||
                localFinal.level == CheckLevel.NEEDS_VERIFICATION -> CheckLevel.NEEDS_VERIFICATION
            else -> CheckLevel.NO_KNOWN_SIGN
        }

        val remoteSources = if (remote.checksPerformed.isNotEmpty()) remote.checksPerformed else remote.checkedSources
        val performed = (listOf("local_url_syntax", "local_blocklist") + remoteSources).distinct()
        val unavailable = buildList {
            addAll(remote.checksUnavailable)
            if (redirectTimedOutOrBlocked && isEmpty()) {
                add("redirect_expansion_${remote.redirectStatus}")
            }
        }.distinct()

        val status = when {
            remote.analysisStatus.equals("failed", ignoreCase = true) -> AnalysisStatus.FAILED
            remote.analysisStatus.equals("unavailable", ignoreCase = true) -> AnalysisStatus.UNAVAILABLE
            remote.analysisStatus.equals("partial", ignoreCase = true) || unavailable.isNotEmpty() -> AnalysisStatus.PARTIAL
            else -> AnalysisStatus.COMPLETE
        }

        val hasGoogleSafeBrowsing = "google_safe_browsing" in performed
        val sourceTag = when {
            redirectTimedOutOrBlocked && vi -> "Kiểm tra một phần (cục bộ + máy chủ chưa mở rộng hết chuyển hướng)"
            redirectTimedOutOrBlocked -> "Partial check (local + server; redirect expansion incomplete)"
            hasGoogleSafeBrowsing && vi -> "Máy chủ (chuyển hướng + blocklist + Safe Browsing)"
            hasGoogleSafeBrowsing -> "Online (redirects + blocklist + Safe Browsing)"
            vi -> "Máy chủ (mở rộng chuyển hướng + danh sách chặn)"
            else -> "Online (redirect expansion + server blocklist)"
        }

        val (headline, advice) = when (mergedLevel) {
            CheckLevel.HIGH_RISK -> Pair(
                if (apkFromUrl) {
                    if (vi) "Đường dẫn dẫn tới file cài đặt APK nguy hiểm" else "Link leads to a risky APK installer"
                } else if (vi) {
                    "Đường dẫn đích có dấu hiệu giả mạo hoặc bị chặn"
                } else {
                    "Destination link is flagged or suspicious"
                },
                if (vi) {
                    "Tuyệt đối không mở đường dẫn, không tải tệp APK và không nhập mật khẩu ngân hàng hay mã OTP. Hãy hỏi người thân trước."
                } else {
                    "Do not open this link, download APKs, or enter banking passwords or OTPs. Verify with family first."
                },
            )
            CheckLevel.NEEDS_VERIFICATION -> Pair(
                if (unexpandedShortlink) {
                    if (vi) "Chưa mở rộng được link rút gọn — cần cảnh giác" else "Unexpanded shortened link — verify first"
                } else if (vi) {
                    "Cần kiểm chứng trước khi mở trang đích"
                } else {
                    "Verify destination before opening"
                },
                if (unexpandedShortlink) {
                    if (vi) {
                        "Link rút gọn chưa kiểm tra được trang đích cuối cùng (do timeout hoặc chặn chuyển hướng). Không bấm mở nếu không rõ người gửi."
                    } else {
                        "Shortened URL destination could not be expanded. Do not open unless you trust the sender."
                    }
                } else if (vi) {
                    "Đường dẫn chuyển hướng tới $finalDomain hoặc chưa dùng kết nối HTTPS mã hóa. Chỉ mở nếu biết chắc người gửi và không nhập mật khẩu/OTP."
                } else {
                    "Link redirects to $finalDomain or lacks HTTPS encryption. Only open if trusted and never enter credentials."
                },
            )
            else -> Pair(
                if (vi) "Chưa thấy dấu hiệu giả mạo trên máy & máy chủ" else "No known phishing signs on device or server",
                if (vi) {
                    val partialNote = if (status == AnalysisStatus.PARTIAL) " Một số bước kiểm tra chuyển hướng chưa hoàn tất." else ""
                    "Đã kiểm tra tên miền đích ($finalDomain) qua danh sách chặn cục bộ & máy chủ.$partialNote Vẫn không nhập OTP hay cài app ngoài CH Play nếu nghi ngờ."
                } else {
                    val partialNote = if (status == AnalysisStatus.PARTIAL) " Some redirect checks were incomplete." else ""
                    "Checked destination domain ($finalDomain) against device & server blocklists.$partialNote Avoid OTPs or external APKs if unsure."
                },
            )
        }

        val combinedEvidence = (remote.evidence + listOfNotNull(finalDomain.takeIf { it.isNotEmpty() }?.let { "domain:$it" }))
            .distinct()
            .take(5)

        return ScamCheckResult(
            level = mergedLevel,
            headline = headline,
            advice = advice,
            reasons = mergedReasons.take(3).toList(),
            extractedUrls = listOf(finalUrl),
            sourceTag = sourceTag,
            analysisStatus = status,
            checksPerformed = performed,
            checksUnavailable = unavailable,
            evidence = combinedEvidence,
            analysisSource = "hybrid",
        )
    }

    private fun translateSignal(signal: String, domain: String, vi: Boolean): String? = when (signal) {
        "google_safe_browsing_match" -> if (vi) "Bị cảnh báo bởi Google Safe Browsing" else "Flagged by Google Safe Browsing"
        "direct_apk_download" -> if (vi) "Trang đích cung cấp tệp cài đặt .apk trực tiếp" else "Destination serves a direct .apk download"
        "punycode" -> if (vi) "Tên miền dùng ký tự đánh lừa (punycode xn--)" else "Domain uses punycode lookalike characters"
        "lookalike_brand" -> if (vi) "Tên miền ($domain) giả giống tên ngân hàng hoặc dịch vụ công" else "Domain ($domain) mimics a bank or public service"
        "suspicious_tld" -> if (vi) "Đuôi tên miền lạ thường xuất hiện ở trang giả mạo" else "Unusual top-level domain often seen in scams"
        "unencrypted_http" -> if (vi) "Trang đích dùng HTTP không mã hóa" else "Destination uses unencrypted HTTP"
        "unexpanded_shortlink" -> if (vi) "Link rút gọn chưa mở rộng được trang đích cuối" else "Shortened URL destination remains unverified"
        else -> null
    }
}
