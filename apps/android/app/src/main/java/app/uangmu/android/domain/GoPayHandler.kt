package app.uangmu.android.domain

object GoPayHandler : SpendHandler {
    override val id: String = "gopay"
    override val name: String = "GoPay"
    override val description: String =
        "Melacak notifikasi pembayaran, top-up, dan uang masuk GoPay berdasarkan arketipe pesan nyata yang telah terverifikasi."
    override val supportedChannels: Set<InputChannel> = setOf(
        InputChannel.ANDROID_NOTIFICATION
    )
    override val role: HandlerRole = HandlerRole.PRIMARY_ACCOUNT
    override val partnerRailAliases: Set<String> = setOf("gopay", "go-pay", "gojek")
    override val androidPackageNames: List<String> = listOf("com.gojek.gopay")

    private val notificationArchetypes: List<NotificationArchetype> = listOf(
        NotificationArchetype(
            id = "gopay.notif.paid_at_id",
            outcome = "expense",
            title = "Pembayaran GoPay (ID)",
            description = "Notifikasi pembayaran GoPay dalam bahasa Indonesia. Akhiran \"- gopay\" dibersihkan agar nama merchant tetap akurat dan tidak salah diklasifikasikan sebagai transfer.",
            templates = listOf("Hore, kamu berhasil membayar {amount} di {merchant}!"),
            templateExample = "Hore, kamu berhasil membayar Rp42.200 di Indomaret - gopay!",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT,
                "paymentRail" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            )
        ) { ctx, slots ->
            val matchAmount = ctx.slotAmount(slots)
            val merchant = SpendHandlerSupport.cleanMerchant(
                raw = slots["merchant"].orEmpty(),
                stripGoPaySuffix = true
            )
            if (merchant.isBlank()) return@NotificationArchetype null
            val kind = if (SpendHandlerSupport.isEwalletOrPocket(merchant)) {
                TransactionKind.TRANSFER
            } else {
                TransactionKind.EXPENSE
            }
            ParsedSignal(
                handlerId = id,
                channel = EvidenceChannel.ANDROID_NOTIFICATION,
                amount = matchAmount,
                direction = TransactionDirection.OUT,
                kind = kind,
                merchant = merchant,
                occurredAt = ctx.notif.postedAt,
                rawSummary = ctx.rawSummary,
                rawPayload = ctx.rawPayload,
                archetypeId = "gopay.notif.paid_at_id",
                claims = EvidenceClaims(
                    amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                    occurredAt = FieldClaim(ctx.notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                    what = FieldClaim(merchant, SpendHandlerSupport.merchantPriority(merchant, FieldPriority.NOTIF_FACT)),
                    paymentRail = FieldClaim("GoPay", FieldPriority.NOTIF_FACT),
                    kind = FieldClaim(kind.value, FieldPriority.NOTIF_FACT),
                    direction = FieldClaim(TransactionDirection.OUT.value, FieldPriority.NOTIF_FACT)
                )
            )
        },
        NotificationArchetype(
            id = "gopay.notif.topup_id",
            outcome = "transfer",
            title = "Top up GoPay (ID)",
            description = "Notifikasi top up saldo GoPay dalam bahasa Indonesia. Dicatat sebagai TRANSFER dan tidak dihitung sebagai pengeluaran.",
            templates = listOf("Top up {amount} via {source} udah masuk."),
            templateExample = "Top up Rp92.000 via BNI udah masuk.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT,
                "paymentRail" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            )
        ) { ctx, slots ->
            val matchAmount = ctx.slotAmount(slots)
            val source = SpendHandlerSupport.cleanMerchant(slots["source"].orEmpty())
            if (source.isBlank()) return@NotificationArchetype null
            val merchant = "Top up via $source"
            ParsedSignal(
                handlerId = id,
                channel = EvidenceChannel.ANDROID_NOTIFICATION,
                amount = matchAmount,
                direction = TransactionDirection.IN,
                kind = TransactionKind.TRANSFER,
                merchant = merchant,
                occurredAt = ctx.notif.postedAt,
                rawSummary = ctx.rawSummary,
                rawPayload = ctx.rawPayload,
                archetypeId = "gopay.notif.topup_id",
                claims = EvidenceClaims(
                    amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                    occurredAt = FieldClaim(ctx.notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                    what = FieldClaim(merchant, FieldPriority.NOTIF_FACT),
                    paymentRail = FieldClaim("GoPay", FieldPriority.NOTIF_FACT),
                    kind = FieldClaim(TransactionKind.TRANSFER.value, FieldPriority.NOTIF_FACT),
                    direction = FieldClaim(TransactionDirection.IN.value, FieldPriority.NOTIF_FACT)
                )
            )
        },
        NotificationArchetype(
            id = "gopay.notif.incoming_id",
            outcome = "income",
            title = "Uang masuk GoPay (ID)",
            description = "Notifikasi penerimaan dana atau transfer masuk ke GoPay dalam bahasa Indonesia. Kredit dari kantong/e-wallet (mis. Tabungan by Jago) diklasifikasikan sebagai TRANSFER.",
            templates = listOf("Anda telah menerima {source} sebanyak {amount}."),
            templateExample = "Anda telah menerima Tabungan by Jago sebanyak Rp92.000.",
            fieldPriorities = listOf(
                "amount" to FieldPriority.BANK_NOTIF_AMOUNT,
                "what" to FieldPriority.NOTIF_FACT,
                "paymentRail" to FieldPriority.NOTIF_FACT,
                "occurredAt" to FieldPriority.NOTIF_TIMESTAMP
            )
        ) { ctx, slots ->
            val source = SpendHandlerSupport.cleanMerchant(slots["source"].orEmpty())
            val matchAmount = ctx.slotAmount(slots)
            if (source.isBlank()) return@NotificationArchetype null
            val isPocketOrWallet = SpendHandlerSupport.isEwalletOrPocket(source)
            val kind = if (isPocketOrWallet) TransactionKind.TRANSFER else TransactionKind.INCOME
            val whatPriority = if (isPocketOrWallet) FieldPriority.RAIL_FALLBACK else FieldPriority.NOTIF_FACT
            val destinationPocket = if (isPocketOrWallet) source else null
            ParsedSignal(
                handlerId = id,
                channel = EvidenceChannel.ANDROID_NOTIFICATION,
                amount = matchAmount,
                direction = TransactionDirection.IN,
                kind = kind,
                merchant = source,
                occurredAt = ctx.notif.postedAt,
                destinationPocket = destinationPocket,
                rawSummary = ctx.rawSummary,
                rawPayload = ctx.rawPayload,
                archetypeId = "gopay.notif.incoming_id",
                claims = EvidenceClaims(
                    amount = FieldClaim(matchAmount, FieldPriority.BANK_NOTIF_AMOUNT),
                    occurredAt = FieldClaim(ctx.notif.postedAt, FieldPriority.NOTIF_TIMESTAMP),
                    what = FieldClaim(source, whatPriority),
                    paymentRail = FieldClaim("GoPay", FieldPriority.NOTIF_FACT),
                    destinationPocket = destinationPocket?.let { FieldClaim(it, FieldPriority.NOTIF_FACT) },
                    kind = FieldClaim(kind.value, FieldPriority.NOTIF_FACT),
                    direction = FieldClaim(TransactionDirection.IN.value, FieldPriority.NOTIF_FACT)
                )
            )
        }
    )

    override val archetypes: List<HandlerArchetypeSpec> = notificationArchetypes.map { it.toSpec() }

    override fun matchesNotification(notif: RawNotificationInput): Boolean =
        androidPackageNames.contains(notif.packageName.trim())

    override fun parseNotification(notif: RawNotificationInput): HandlerParseResult =
        NotificationArchetypeEngine.parse(id, name, notif, notificationArchetypes)
}
