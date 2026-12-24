package com.rushikesh.eva.phone

object PhoneSafetyGate {
    private val blockedPrefixes = listOf(
        // UPI & Payment Apps
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
        "in.org.npci.upiapp",
        "com.dreamplug.androidapp",
        "com.mobikwik_new",
        "com.freecharge.android",
        "in.amazon.mShop.android.shopping",
        "com.amazon.mShop.android.shopping",
        "com.flipkart.android",
        "money.jupiter",
        "com.epifi.paisa",
        "indwin.c3.shareapp",
        // Banking & Demat
        "com.sbi.",
        "com.csam.icici",
        "com.snapwork.hdfc",
        "com.axis.",
        "com.msf.kbank",
        "com.infrasofttech.",
        "com.bankofbaroda.",
        "com.fss.",
        "com.nextbillion.groww",
        "com.zerodha.",
        "in.upstox.",
        "com.angelbroking.",
        // 2FA, Password Managers & Installers
        "com.google.android.apps.authenticator2",
        "com.azure.authenticator",
        "com.authy.authy",
        "com.x8bit.bitwarden",
        "com.onepassword.",
        "com.lastpass.",
        "com.dashlane",
        "keepass2android.",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.oplus.appdetail",
        "com.oplus.safecenter",
        "com.oneplus.security"
    )

    private val blockedSchemes = listOf("upi:", "tez:", "phonepe:", "paytmmp:", "gpay:")

    private val otpKeywords = listOf(
        "otp", "one time password", "one-time password", "verification code",
        "security code", "login code", "upi pin", "mpin", "cvv", "a/c ",
        "debited", "credited", "txn ", "transaction", "password reset"
    )

    private val securityScreenKeywords = listOf(
        "screen lock", "fingerprint", "face unlock", "device admin",
        "factory reset", "erase all data", "reset phone", "uninstall",
        "enter upi pin", "enter mpin", "verify pin", "enter password",
        "restricted settings", "accessibility"
    )

    private val otpDigitRegex = Regex("""\b\d{4,8}\b""")

    fun isPackageBlocked(pkg: String?): Boolean {
        val low = pkg?.trim()?.lowercase().orEmpty()
        if (low.isBlank()) return false
        return blockedPrefixes.any { low == it || low.startsWith(it) || low.contains(it) }
    }

    fun isUrlBlocked(url: String?): Boolean {
        val low = url?.trim()?.lowercase().orEmpty()
        return blockedSchemes.any { low.startsWith(it) }
    }

    fun isNotificationSensitive(pkg: String?, title: String, text: String): Boolean {
        if (isPackageBlocked(pkg)) return true
        val low = "$title $text".lowercase()
        if (otpKeywords.any { low.contains(it) }) return true
        if (otpDigitRegex.containsMatchIn(low) && (low.contains("code") || low.contains("verify") || low.contains("bank") || low.contains("rs.") || low.contains("inr"))) {
            return true
        }
        return false
    }

    fun isSecurityScreen(pkg: String?, combinedText: String): Boolean {
        if (isPackageBlocked(pkg)) return true
        val lowPkg = pkg?.lowercase().orEmpty()
        val lowTxt = combinedText.lowercase()
        if (lowPkg.contains("settings") && securityScreenKeywords.any { lowTxt.contains(it) }) {
            return true
        }
        if (lowTxt.contains("enter upi pin") || lowTxt.contains("confirm payment") || lowTxt.contains("erase all data")) {
            return true
        }
        return false
    }
}
