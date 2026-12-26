package app.uangmu.android.domain

object HandlerRegistry {
    val handlers: List<SpendHandler> = listOf(BankJagoHandler)

    fun findById(id: String): SpendHandler? =
        handlers.firstOrNull { it.id == id }

    fun findForEmail(email: RawEmailInput): SpendHandler? =
        handlers.firstOrNull { it.matchesEmail(email) }

    fun findForNotification(notif: RawNotificationInput): SpendHandler? =
        handlers.firstOrNull { it.matchesNotification(notif) }

    fun allAndroidPackages(): Set<String> =
        handlers.flatMap { it.androidPackageNames }.toSet()

    fun allEmailSenders(): List<String> =
        handlers.flatMap { it.emailSenderAddresses }.distinct()
}
