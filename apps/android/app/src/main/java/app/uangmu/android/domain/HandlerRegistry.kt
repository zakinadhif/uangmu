package app.uangmu.android.domain

object HandlerRegistry {
    val handlers: List<SpendHandler> = listOf(BankJagoHandler, GoPayHandler)

    fun findById(id: String): SpendHandler? =
        handlers.firstOrNull { it.id == id }

    fun findForEmail(email: RawEmailInput): SpendHandler? =
        handlers.firstOrNull { InputChannel.EMAIL in it.supportedChannels && it.matchesEmail(email) }

    fun findForNotification(notif: RawNotificationInput): SpendHandler? =
        handlers.firstOrNull { InputChannel.ANDROID_NOTIFICATION in it.supportedChannels && it.matchesNotification(notif) }

    fun isOperational(handler: SpendHandler, activeChannels: Set<InputChannel>): Boolean =
        handler.supportedChannels.any { it in activeChannels }

    fun allAndroidPackages(): Set<String> =
        handlers
            .filter { InputChannel.ANDROID_NOTIFICATION in it.supportedChannels }
            .flatMap { it.androidPackageNames }
            .toSet()

    fun allEmailSenders(): List<String> =
        handlers
            .filter { InputChannel.EMAIL in it.supportedChannels }
            .flatMap { it.emailSenderAddresses }
            .distinct()

    fun allEmailSendersFor(enabledHandlerIds: Set<String>): List<String> =
        handlers
            .filter { it.id in enabledHandlerIds && InputChannel.EMAIL in it.supportedChannels }
            .flatMap { it.emailSenderAddresses }
            .distinct()
}
