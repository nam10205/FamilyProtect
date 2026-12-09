package com.example.familyprotect.core

/** Bank hotline entry for emergency account locking. */
data class BankHotline(
    val name: String,
    val display: String,
) {
    val dialUri: String
        get() = BankHotlines.dialUri(display)
}

/** Curated bank hotlines and emergency dial URIs. */
object BankHotlines {
    const val POLICE_NUMBER = "113"
    val policeDialUri: String
        get() = dialUri(POLICE_NUMBER)

    val all: List<BankHotline> = listOf(
        BankHotline("Vietcombank", "1900 54 54 13"),
        BankHotline("Agribank", "1900 558 818"),
        BankHotline("BIDV", "1900 9247"),
        BankHotline("VietinBank", "1900 558 868"),
        BankHotline("Techcombank", "1800 588 822"),
        BankHotline("MB Bank", "1900 545 426"),
    )

    fun dialUri(number: String): String =
        "tel:${number.filterNot(Char::isWhitespace)}"
}
