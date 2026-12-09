package com.example.familyprotect.call

/**
 * Known banking and remote-control apps monitored during calls with unknown numbers.
 */
object RiskyApps {
    val banks: Map<String, String> = mapOf(
        "com.vnpay.Agribank3g" to "Agribank",
        "com.VCB" to "Vietcombank",
        "com.vnpay.bidv" to "BIDV",
        "com.mbmobile" to "MB",
        "com.vnpay.vpbankonline" to "VPBank NEO",
        "mobile.acb.com.vn" to "ACB ONE",
        "vn.com.techcombank.bb.app" to "Techcombank",
        "com.tpb.mb.gprsandroid" to "TPBank",
    )

    val remote: Map<String, String> = mapOf(
        "com.anydesk.anydeskandroid" to "AnyDesk",
        "com.teamviewer.quicksupport.market" to "TeamViewer",
        "com.teamviewer.teamviewer.market.mobile" to "TeamViewer",
        "com.rustdesk.rustdesk" to "RustDesk",
    )

    fun labelOf(pkg: String): String? = banks[pkg] ?: remote[pkg]
}
