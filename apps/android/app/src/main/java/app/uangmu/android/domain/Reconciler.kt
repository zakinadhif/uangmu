package app.uangmu.android.domain

import kotlin.math.abs
import kotlin.math.max

object Reconciler {
    private val IGNORED_TOKENS = setOf(
        "pt", "cv", "tbk", "ud", "toko", "warung",
        "payment", "pembayaran", "qris", "to", "ke",
        "dari", "from", "the", "and", "dan", "di"
    )

    private const val COMPLEMENTARY_TRANSFER_WINDOW_MS = 60L * 1000L
    private const val MODE_B_WINDOW_MS = 10L * 60L * 1000L
    private const val MODE_C_TOLERANCE_WINDOW_MS = 30L * 60L * 1000L
    private const val MODE_D_WINDOW_MS = 2L * 60L * 60L * 1000L

    fun normalizeMerchantForMatch(merchant: String): String =
        merchant.lowercase()
            .replace("&", " ")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun meaningfulTokens(merchant: String): Set<String> {
        val norm = normalizeMerchantForMatch(merchant)
        if (norm.isEmpty()) return emptySet()
        val raw = norm.split(" ").filter { it.isNotBlank() }
        val filtered = raw.filter { it !in IGNORED_TOKENS }
        return (if (filtered.isNotEmpty()) filtered else raw).toSet()
    }

    fun merchantsMatch(a: String, b: String): Boolean {
        val normA = normalizeMerchantForMatch(a)
        val normB = normalizeMerchantForMatch(b)
        if (normA.isEmpty() || normB.isEmpty()) return false
        if (normA == normB) return true

        val shorter = if (normA.length <= normB.length) normA else normB
        val longer = if (normA.length <= normB.length) normB else normA
        if (shorter.length >= 4) {
            // Word-boundary containment (avoids "dana" matching "perdana")
            val boundary = Regex("(?:^|\\s)${Regex.escape(shorter)}(?:\\s|$)")
            if (boundary.containsMatchIn(longer)) return true
            // Prefix match handles Android-truncated merchant names (e.g., "madur" vs "madura")
            if (longer.startsWith(shorter)) return true
        }

        val tokensA = meaningfulTokens(a)
        val tokensB = meaningfulTokens(b)
        if (tokensA.isEmpty() || tokensB.isEmpty()) return false

        val intersection = tokensA.count { it in tokensB }
        val union = tokensA.size + tokensB.size - intersection
        val jaccard = if (union > 0) intersection.toDouble() / union.toDouble() else 0.0
        return jaccard >= 0.6 || intersection >= 2
    }

    private fun aliasMatches(value: String?, aliases: Set<String>): Boolean {
        if (value.isNullOrBlank() || aliases.isEmpty()) return false
        val norm = normalizeMerchantForMatch(value)
        if (norm.isEmpty()) return false
        return aliases.any { raw ->
            val alias = normalizeMerchantForMatch(raw)
            alias.isNotEmpty() && (
                norm == alias ||
                    Regex("(?:^|\\s)${Regex.escape(alias)}(?:\\s|$)").containsMatchIn(norm)
                )
        }
    }

    private fun absTimeDeltaMs(isoA: String, isoB: String): Long? {
        val a = IdrAndWib.parseIsoToEpochMs(isoA) ?: return null
        val b = IdrAndWib.parseIsoToEpochMs(isoB) ?: return null
        return abs(a - b)
    }

    private fun hasDuplicateHandlerChannel(entry: UangmuEntry, handlerId: String, channel: EvidenceChannel): Boolean =
        entry.evidences.any { it.handlerId == handlerId && it.channel == channel }

    private fun kindsCompatibleForModeA(
        direction: TransactionDirection,
        entryKind: TransactionKind,
        signalKind: TransactionKind
    ): Boolean {
        if (entryKind == signalKind) return true
        return when (direction) {
            TransactionDirection.OUT ->
                (entryKind == TransactionKind.EXPENSE && signalKind == TransactionKind.TRANSFER) ||
                    (entryKind == TransactionKind.TRANSFER && signalKind == TransactionKind.EXPENSE)
            TransactionDirection.IN ->
                (entryKind == TransactionKind.INCOME && signalKind == TransactionKind.TRANSFER) ||
                    (entryKind == TransactionKind.TRANSFER && signalKind == TransactionKind.INCOME)
        }
    }

    data class MatchResult(val entry: UangmuEntry, val reason: String)

    /**
     * Cashflow reconciliation engine:
     * - Complementary transfer burst: distinct archetypes from same handler/channel within 60s
     * - Mode A: Same-handler multi-channel (exact amount, externalTxId / merchantPan / sourcePocket / merchant similarity)
     * - Mode B: Linked-rail cross-handler pair (OUT expense pairs & opposite-direction TRANSFER leg pairs)
     * - Mode C: Enrichment-only receipt attachment (OUT expense only)
     * - Mode D: Manual-first + bank-later binding (unambiguous single candidate only)
     */
    fun findMatchingEntry(
        cycleId: String,
        signal: ParsedSignal,
        existingEntries: List<UangmuEntry>,
        incomingRole: HandlerRole = HandlerRole.PRIMARY_ACCOUNT,
        incomingPartnerAliases: Set<String> = emptySet()
    ): MatchResult? {
        val signalDateKey = IdrAndWib.getWibDateKey(signal.occurredAt)

        // Complementary same-handler transfer burst (e.g., GoPay topup_id + incoming_id 155ms apart)
        if (signal.kind == TransactionKind.TRANSFER && signal.archetypeId.isNotBlank()) {
            val burstCandidate = existingEntries
                .filter { entry ->
                    entry.cycleId == cycleId &&
                        entry.kind == TransactionKind.TRANSFER &&
                        entry.direction == signal.direction &&
                        entry.amount == signal.amount &&
                        entry.handlerId == signal.handlerId &&
                        entry.evidences.any { it.handlerId == signal.handlerId && it.channel == signal.channel } &&
                        entry.evidences.none { it.archetypeId == signal.archetypeId } &&
                        (absTimeDeltaMs(entry.occurredAt, signal.occurredAt)?.let { it <= COMPLEMENTARY_TRANSFER_WINDOW_MS } ?: false)
                }
                .minByOrNull { absTimeDeltaMs(it.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE }
            if (burstCandidate != null) {
                return MatchResult(burstCandidate, "complementary_transfer_pair")
            }
        }

        val basePool = existingEntries
            .filter { entry ->
                entry.cycleId == cycleId &&
                    !hasDuplicateHandlerChannel(entry, signal.handlerId, signal.channel)
            }
            .sortedBy { it.createdAt }

        val sameDirPool = basePool.filter { it.direction == signal.direction }

        // Mode A: Same-handler multi-channel (non-timing, exact amount)
        val modeACandidates = sameDirPool.filter { entry ->
            entry.amount == signal.amount &&
                kindsCompatibleForModeA(signal.direction, entry.kind, signal.kind) &&
                (entry.handlerId == signal.handlerId || entry.evidences.any { it.handlerId == signal.handlerId })
        }
        val incomingRef = signal.externalTxId?.trim()?.lowercase().orEmpty()
        if (incomingRef.isNotEmpty()) {
            for (candidate in modeACandidates) {
                val candidateRef = candidate.externalTxId?.trim()?.lowercase().orEmpty()
                if (candidateRef == incomingRef ||
                    candidate.evidences.any { it.externalTxId?.trim()?.lowercase() == incomingRef }
                ) {
                    return MatchResult(candidate, "external_tx_id")
                }
            }
        }
        val incomingPan = signal.claims.merchantPan?.value?.trim()?.lowercase().orEmpty()
        if (incomingPan.isNotEmpty()) {
            for (candidate in modeACandidates) {
                if (candidate.evidences.any { it.claims.merchantPan?.value?.trim()?.lowercase() == incomingPan }) {
                    return MatchResult(candidate, "merchant_pan")
                }
            }
        }
        val incomingSourcePocket = signal.sourcePocket?.trim()?.lowercase().orEmpty()
        if (signal.kind == TransactionKind.TRANSFER && incomingSourcePocket.isNotEmpty()) {
            for (candidate in modeACandidates) {
                if (candidate.kind == TransactionKind.TRANSFER &&
                    (candidate.sourcePocket?.trim()?.lowercase() == incomingSourcePocket ||
                        candidate.evidences.any { it.claims.sourcePocket?.value?.trim()?.lowercase() == incomingSourcePocket })
                ) {
                    return MatchResult(candidate, "source_pocket")
                }
            }
        }
        for (candidate in modeACandidates) {
            if (merchantsMatch(signal.merchant, candidate.merchant) ||
                candidate.evidences.any { merchantsMatch(signal.merchant, it.merchant) }
            ) {
                return MatchResult(candidate, "attribute_fingerprint")
            }
        }

        // Mode B: Linked-rail cross-handler pair (PRIMARY_ACCOUNT)
        if (incomingRole == HandlerRole.PRIMARY_ACCOUNT &&
            signal.direction == TransactionDirection.OUT &&
            signal.kind == TransactionKind.EXPENSE
        ) {
            val incomingRail = signal.claims.paymentRail?.value
            val modeBCandidates = sameDirPool.filter { entry ->
                val entryHandlerIds = buildSet {
                    add(entry.handlerId)
                    entry.evidences.forEach { add(it.handlerId) }
                }
                if (entry.kind != TransactionKind.EXPENSE ||
                    signal.handlerId in entryHandlerIds ||
                    entry.amount != signal.amount
                ) return@filter false
                val entryRailMatchesIncoming =
                    aliasMatches(entry.paymentRail, incomingPartnerAliases) ||
                        (entry.needsContext && aliasMatches(entry.merchant, incomingPartnerAliases)) ||
                        entry.evidences.any { aliasMatches(it.claims.paymentRail?.value, incomingPartnerAliases) }
                val entryPartnerAliases = buildSet {
                    for (hid in entryHandlerIds) {
                        add(hid)
                        add(hid.replace('-', ' '))
                        HandlerRegistry.findById(hid)?.partnerRailAliases?.let(::addAll)
                    }
                }
                val incomingRailMatchesEntry =
                    incomingRail != null && (
                        aliasMatches(incomingRail, entryPartnerAliases) ||
                            (entry.paymentRail != null && normalizeMerchantForMatch(incomingRail) == normalizeMerchantForMatch(entry.paymentRail))
                        )
                if (!entryRailMatchesIncoming && !incomingRailMatchesEntry) return@filter false

                val bothNotif = signal.channel == EvidenceChannel.ANDROID_NOTIFICATION &&
                    entry.evidences.any { it.channel == EvidenceChannel.ANDROID_NOTIFICATION } &&
                    entry.evidences.none { it.channel == EvidenceChannel.EMAIL }
                if (bothNotif) {
                    val delta = absTimeDeltaMs(entry.occurredAt, signal.occurredAt)
                    delta != null && delta <= MODE_B_WINDOW_MS
                } else {
                    entry.occurredDateKey == signalDateKey
                }
            }
            if (modeBCandidates.size == 1) {
                return MatchResult(modeBCandidates.first(), "linked_rail_pair")
            }
            if (modeBCandidates.size > 1) {
                val closest = modeBCandidates.minByOrNull { absTimeDeltaMs(it.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE }
                if (closest != null) return MatchResult(closest, "linked_rail_pair")
            }
        }

        // Mode B (Transfer legs): Cross-account opposite-direction TRANSFER pair (e.g., Jago OUT + GoPay IN)
        if (incomingRole == HandlerRole.PRIMARY_ACCOUNT && signal.kind == TransactionKind.TRANSFER) {
            val incomingRail = signal.claims.paymentRail?.value
            val transferLegCandidates = basePool.filter { entry ->
                val entryHandlerIds = buildSet {
                    add(entry.handlerId)
                    entry.evidences.forEach { add(it.handlerId) }
                }
                if (entry.kind != TransactionKind.TRANSFER ||
                    entry.direction == signal.direction ||
                    signal.handlerId in entryHandlerIds ||
                    entry.amount != signal.amount
                ) return@filter false

                val entryMatchesIncoming =
                    aliasMatches(entry.paymentRail, incomingPartnerAliases) ||
                        aliasMatches(entry.merchant, incomingPartnerAliases) ||
                        aliasMatches(entry.sourcePocket, incomingPartnerAliases) ||
                        aliasMatches(entry.destinationPocket, incomingPartnerAliases) ||
                        entry.evidences.any { aliasMatches(it.claims.paymentRail?.value, incomingPartnerAliases) }

                val entryPartnerAliases = buildSet {
                    for (hid in entryHandlerIds) {
                        add(hid)
                        add(hid.replace('-', ' '))
                        HandlerRegistry.findById(hid)?.partnerRailAliases?.let(::addAll)
                    }
                }
                val incomingMatchesEntry =
                    aliasMatches(incomingRail, entryPartnerAliases) ||
                        aliasMatches(signal.merchant, entryPartnerAliases) ||
                        aliasMatches(signal.sourcePocket, entryPartnerAliases) ||
                        aliasMatches(signal.destinationPocket, entryPartnerAliases)

                if (!entryMatchesIncoming && !incomingMatchesEntry) return@filter false

                val hasEmail = signal.channel == EvidenceChannel.EMAIL ||
                    entry.evidences.any { it.channel == EvidenceChannel.EMAIL }
                if (hasEmail) {
                    entry.occurredDateKey == signalDateKey
                } else {
                    val delta = absTimeDeltaMs(entry.occurredAt, signal.occurredAt)
                    delta != null && delta <= MODE_B_WINDOW_MS
                }
            }
            if (transferLegCandidates.isNotEmpty()) {
                val closest = transferLegCandidates.minByOrNull { absTimeDeltaMs(it.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE }
                if (closest != null) return MatchResult(closest, "linked_transfer_pair")
            }
        }

        // Mode C: Enrichment-only receipt attachment (OUT expense, ±1 WIB day, platform alias match)
        if (incomingRole == HandlerRole.ENRICHMENT_ONLY &&
            signal.direction == TransactionDirection.OUT &&
            signal.kind == TransactionKind.EXPENSE
        ) {
            val modeCPool = sameDirPool.filter { entry ->
                if (entry.kind != TransactionKind.EXPENSE) return@filter false
                val dayDiff = abs(IdrAndWib.diffWibDays(entry.occurredDateKey, signalDateKey))
                if (dayDiff > 1) return@filter false
                aliasMatches(entry.paymentRail, incomingPartnerAliases) ||
                    aliasMatches(entry.merchant, incomingPartnerAliases) ||
                    entry.evidences.any { aliasMatches(it.claims.paymentRail?.value, incomingPartnerAliases) }
            }
            // Priority 1: exact amount
            val exactHit = modeCPool
                .filter { it.amount == signal.amount }
                .minByOrNull { absTimeDeltaMs(it.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE }
            if (exactHit != null) {
                return MatchResult(exactHit, "enrichment_receipt")
            }
            // Priority 2: bounded fee/voucher/tip tolerance with tight timestamp match
            val toleranceHits = modeCPool.filter { entry ->
                val maxDelta = max(5_000L, (entry.amount * 0.10).toLong())
                val amountOk = abs(entry.amount - signal.amount) <= maxDelta
                val deltaMs = absTimeDeltaMs(entry.occurredAt, signal.occurredAt)
                amountOk && deltaMs != null && deltaMs <= MODE_C_TOLERANCE_WINDOW_MS
            }
            if (toleranceHits.size == 1) {
                return MatchResult(toleranceHits.first(), "enrichment_receipt")
            }
        }

        // Mode D: Manual-first + bank-later (unambiguous single candidate only)
        if (incomingRole == HandlerRole.PRIMARY_ACCOUNT) {
            val manualOnlyHits = sameDirPool.filter { entry ->
                entry.kind == signal.kind &&
                    entry.amount == signal.amount &&
                    entry.status == EntryStatus.ACTIVE &&
                    entry.evidences.isNotEmpty() &&
                    entry.evidences.all { it.channel == EvidenceChannel.MANUAL } &&
                    entry.occurredDateKey == signalDateKey &&
                    (absTimeDeltaMs(entry.occurredAt, signal.occurredAt)?.let { it <= MODE_D_WINDOW_MS } ?: false)
            }
            if (manualOnlyHits.size == 1) {
                return MatchResult(manualOnlyHits.first(), "manual_first_bind")
            }
        }

        return null
    }

    private fun channelPriority(channel: EvidenceChannel): Int = when (channel) {
        EvidenceChannel.MANUAL -> 3
        EvidenceChannel.EMAIL -> 2
        EvidenceChannel.ANDROID_NOTIFICATION -> 1
    }

    fun resolveMergedMerchant(
        existingMerchant: String,
        existingChannels: List<EvidenceChannel>,
        incomingMerchant: String,
        incomingChannel: EvidenceChannel,
        userEdited: Boolean
    ): String {
        if (userEdited) return existingMerchant
        val maxExisting = existingChannels.maxOfOrNull(::channelPriority) ?: 0
        val incomingScore = channelPriority(incomingChannel)
        if (incomingScore > maxExisting) return incomingMerchant
        if (incomingScore == maxExisting && incomingMerchant.trim().length > existingMerchant.trim().length) {
            return incomingMerchant
        }
        return existingMerchant
    }
}
