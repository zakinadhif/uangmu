package app.uangmu.android.domain

import kotlin.math.abs
import kotlin.math.max

sealed interface ReconcileDecision {
    data class AutoMerge(val entry: UangmuEntry, val reason: String) : ReconcileDecision
    data class SuggestMerge(val candidates: List<UangmuEntry>, val reason: String) : ReconcileDecision
    data object NoMatch : ReconcileDecision
}

object Reconciler {
    private val IGNORED_TOKENS = setOf(
        "pt", "cv", "tbk", "ud", "toko", "warung",
        "payment", "pembayaran", "qris", "to", "ke",
        "dari", "from", "the", "and", "dan", "di"
    )

    const val CONTINUOUS_WINDOW_DAYS = 7
    private const val CONTINUOUS_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L
    private const val COMPLEMENTARY_TRANSFER_WINDOW_MS = 60L * 1000L
    private const val MODE_B_WINDOW_MS = 10L * 60L * 1000L
    private const val MODE_B_SUGGEST_WINDOW_MS = 2L * 60L * 60L * 1000L
    private const val MODE_C_TOLERANCE_WINDOW_MS = 30L * 60L * 1000L
    private const val MODE_D_WINDOW_MS = 2L * 60L * 60L * 1000L
    private const val MANUAL_MERGE_WINDOW_MS = 24L * 60L * 60L * 1000L

    fun signalExclusionKey(
        handlerId: String,
        channel: EvidenceChannel,
        amount: Long,
        occurredAt: String,
        externalTxId: String?,
        merchant: String
    ): String {
        val ref = externalTxId?.trim()?.lowercase().orEmpty()
        val tail = if (ref.isNotEmpty()) "ref:$ref" else "m:${normalizeMerchantForMatch(merchant)}"
        return "${handlerId.trim().lowercase()}|${channel.value}|$amount|${occurredAt.trim()}|$tail"
    }

    fun evidenceExclusionKey(ev: EntryEvidence): String =
        signalExclusionKey(
            handlerId = ev.handlerId,
            channel = ev.channel,
            amount = ev.amount,
            occurredAt = ev.occurredAt,
            externalTxId = ev.externalTxId,
            merchant = ev.merchant
        )

    fun orderedExclusionPair(a: String, b: String): Pair<String, String> =
        if (a <= b) a to b else b to a

    private fun isExcludedAgainstSignal(
        entry: UangmuEntry,
        signalKey: String,
        exclusions: Set<Pair<String, String>>
    ): Boolean {
        if (exclusions.isEmpty()) return false
        return entry.evidences.any { ev ->
            orderedExclusionPair(signalKey, evidenceExclusionKey(ev)) in exclusions
        }
    }

    private fun isPairExcluded(
        a: UangmuEntry,
        b: UangmuEntry,
        exclusions: Set<Pair<String, String>>
    ): Boolean {
        if (exclusions.isEmpty()) return false
        for (evA in a.evidences) {
            val kA = evidenceExclusionKey(evA)
            for (evB in b.evidences) {
                if (orderedExclusionPair(kA, evidenceExclusionKey(evB)) in exclusions) return true
            }
        }
        return false
    }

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

    private fun merchantMatchQuality(a: String, b: String): Int {
        val normA = normalizeMerchantForMatch(a)
        val normB = normalizeMerchantForMatch(b)
        if (normA.isEmpty() || normB.isEmpty()) return -1
        if (normA == normB) return 2

        val shorter = if (normA.length <= normB.length) normA else normB
        val longer = if (normA.length <= normB.length) normB else normA
        if (shorter.length >= 4) {
            val boundary = Regex("(?:^|\\s)${Regex.escape(shorter)}(?:\\s|$)")
            if (boundary.containsMatchIn(longer)) return 1
            if (longer.startsWith(shorter)) return 1
        }

        val tokensA = meaningfulTokens(a)
        val tokensB = meaningfulTokens(b)
        if (tokensA.isEmpty() || tokensB.isEmpty()) return -1

        val intersection = tokensA.count { it in tokensB }
        val union = tokensA.size + tokensB.size - intersection
        val jaccard = if (union > 0) intersection.toDouble() / union.toDouble() else 0.0
        return if (jaccard >= 0.6 || intersection >= 2) 0 else -1
    }

    fun merchantsMatch(a: String, b: String): Boolean = merchantMatchQuality(a, b) >= 0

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

    private fun withinContinuousWindow(entry: UangmuEntry, signal: ParsedSignal, signalDateKey: String): Boolean {
        val deltaMs = absTimeDeltaMs(entry.occurredAt, signal.occurredAt)
        if (deltaMs != null) return deltaMs <= CONTINUOUS_WINDOW_MS
        return abs(IdrAndWib.diffWibDays(entry.occurredDateKey, signalDateKey)) <= CONTINUOUS_WINDOW_DAYS
    }

    private fun hasDuplicateHandlerChannel(entry: UangmuEntry, handlerId: String, channel: EvidenceChannel): Boolean =
        entry.evidences.any { it.handlerId == handlerId && it.channel == channel }

    private fun matchesAmount(entry: UangmuEntry, amount: Long): Boolean =
        entry.amount == amount || entry.evidences.any { it.amount == amount }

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

    private fun directionMatchesForSameHandler(entry: UangmuEntry, signal: ParsedSignal): Boolean {
        val sameHandlerEvs = entry.evidences.filter { it.handlerId == signal.handlerId }
        val explicitDirs = sameHandlerEvs.mapNotNull { it.claims.direction?.value?.let(TransactionDirection::fromValue) }
        return if (explicitDirs.isNotEmpty()) {
            signal.direction in explicitDirs
        } else {
            entry.direction == signal.direction
        }
    }

    private fun kindMatchesForSameHandler(entry: UangmuEntry, signal: ParsedSignal): Boolean {
        if (kindsCompatibleForModeA(signal.direction, entry.kind, signal.kind)) return true
        val sameHandlerKinds = entry.evidences
            .filter { it.handlerId == signal.handlerId }
            .mapNotNull { it.claims.kind?.value?.let(TransactionKind::fromValue) }
        return sameHandlerKinds.any { kindsCompatibleForModeA(signal.direction, it, signal.kind) }
    }

    private fun hasOppositeDirectionForTransferLeg(entry: UangmuEntry, signalDirection: TransactionDirection): Boolean {
        val evDirs = entry.evidences.mapNotNull { it.claims.direction?.value?.let(TransactionDirection::fromValue) }
        return if (evDirs.isNotEmpty()) {
            evDirs.any { it != signalDirection }
        } else {
            entry.direction != signalDirection
        }
    }

    private data class ScoredModeACandidate(
        val entry: UangmuEntry,
        val reason: String,
        val tier: Int,
        val sameWibDay: Int,
        val deltaMs: Long,
        val merchantQuality: Int
    )

    /**
     * Continuous-timeline cashflow reconciliation engine (no cycleId lock):
     * - Complementary transfer burst: distinct archetypes from same handler/channel within 60s
     * - Mode A: Same-handler multi-channel (global exact externalTxId, ±7d window otherwise,
     *           ranked scoring, same-handler leg direction check, evidence-level amount match)
     * - Mode B: Linked-rail cross-handler pair (strict AutoMerge + near-miss SuggestMerge)
     * - Mode C: Enrichment-only receipt attachment (exact AutoMerge, tolerance tie SuggestMerge)
     * - Mode D: Manual-first + bank-later binding (single AutoMerge, ambiguous SuggestMerge)
     */
    fun findMatchingEntry(
        signal: ParsedSignal,
        existingEntries: List<UangmuEntry>,
        incomingRole: HandlerRole = HandlerRole.PRIMARY_ACCOUNT,
        incomingPartnerAliases: Set<String> = emptySet(),
        exclusions: Set<Pair<String, String>> = emptySet()
    ): ReconcileDecision {
        val signalDateKey = IdrAndWib.getWibDateKey(signal.occurredAt)
        val signalKey = signalExclusionKey(
            handlerId = signal.handlerId,
            channel = signal.channel,
            amount = signal.amount,
            occurredAt = signal.occurredAt,
            externalTxId = signal.externalTxId,
            merchant = signal.merchant
        )
        val nonExcluded = existingEntries.filterNot { isExcludedAgainstSignal(it, signalKey, exclusions) }

        // Complementary same-handler transfer burst (e.g., GoPay topup_id + incoming_id 155ms apart)
        if (signal.kind == TransactionKind.TRANSFER && signal.archetypeId.isNotBlank()) {
            val burstCandidate = nonExcluded
                .filter { entry ->
                    entry.kind == TransactionKind.TRANSFER &&
                        directionMatchesForSameHandler(entry, signal) &&
                        matchesAmount(entry, signal.amount) &&
                        entry.handlerId == signal.handlerId &&
                        entry.evidences.any { it.handlerId == signal.handlerId && it.channel == signal.channel } &&
                        entry.evidences.none { it.archetypeId == signal.archetypeId } &&
                        (absTimeDeltaMs(entry.occurredAt, signal.occurredAt)?.let { it <= COMPLEMENTARY_TRANSFER_WINDOW_MS } ?: false)
                }
                .minByOrNull { absTimeDeltaMs(it.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE }
            if (burstCandidate != null) {
                return ReconcileDecision.AutoMerge(burstCandidate, "complementary_transfer_pair")
            }
        }

        val basePool = nonExcluded.filter { entry ->
            !hasDuplicateHandlerChannel(entry, signal.handlerId, signal.channel)
        }
        val sameDirPool = basePool.filter { it.direction == signal.direction }

        // Mode A: Same-handler multi-channel (evidence-level amount + same-handler direction + ranked scoring)
        val modeAPool = basePool.filter { entry ->
            (entry.handlerId == signal.handlerId || entry.evidences.any { it.handlerId == signal.handlerId }) &&
                matchesAmount(entry, signal.amount) &&
                directionMatchesForSameHandler(entry, signal) &&
                kindMatchesForSameHandler(entry, signal)
        }
        val incomingRef = signal.externalTxId?.trim()?.lowercase().orEmpty()
        val incomingPan = signal.claims.merchantPan?.value?.trim()?.lowercase().orEmpty()
        val incomingSourcePocket = signal.sourcePocket?.trim()?.lowercase().orEmpty()

        val scoredModeA = modeAPool.mapNotNull { candidate ->
            val deltaMs = absTimeDeltaMs(candidate.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE
            val sameDay = if (candidate.occurredDateKey == signalDateKey) 1 else 0
            val inWindow = withinContinuousWindow(candidate, signal, signalDateKey)

            // Tier 4: Global exact externalTxId lookup (allowed beyond ±7d)
            if (incomingRef.isNotEmpty()) {
                val refHit = candidate.externalTxId?.trim()?.lowercase() == incomingRef ||
                    candidate.evidences.any { it.externalTxId?.trim()?.lowercase() == incomingRef }
                if (refHit) {
                    return@mapNotNull ScoredModeACandidate(candidate, "external_tx_id", 4, sameDay, deltaMs, 2)
                }
            }

            if (!inWindow) return@mapNotNull null

            // Tier 3: QRIS merchant PAN
            if (incomingPan.isNotEmpty() &&
                candidate.evidences.any { it.claims.merchantPan?.value?.trim()?.lowercase() == incomingPan }
            ) {
                return@mapNotNull ScoredModeACandidate(candidate, "merchant_pan", 3, sameDay, deltaMs, 1)
            }

            // Tier 2: Source pocket (for TRANSFER)
            if (signal.kind == TransactionKind.TRANSFER && incomingSourcePocket.isNotEmpty() &&
                candidate.kind == TransactionKind.TRANSFER &&
                (candidate.sourcePocket?.trim()?.lowercase() == incomingSourcePocket ||
                    candidate.evidences.any { it.claims.sourcePocket?.value?.trim()?.lowercase() == incomingSourcePocket })
            ) {
                return@mapNotNull ScoredModeACandidate(candidate, "source_pocket", 2, sameDay, deltaMs, 1)
            }

            // Tier 1: Merchant similarity fingerprint
            val bestQuality = max(
                merchantMatchQuality(signal.merchant, candidate.merchant),
                candidate.evidences.maxOfOrNull { merchantMatchQuality(signal.merchant, it.merchant) } ?: -1
            )
            if (bestQuality >= 0) {
                return@mapNotNull ScoredModeACandidate(candidate, "attribute_fingerprint", 1, sameDay, deltaMs, bestQuality)
            }
            null
        }
        val bestModeA = scoredModeA.maxWithOrNull(
            compareBy<ScoredModeACandidate>(
                { it.tier },
                { it.sameWibDay },
                { -it.deltaMs },
                { it.merchantQuality },
                { it.entry.createdAt }
            )
        )
        if (bestModeA != null) {
            return ReconcileDecision.AutoMerge(bestModeA.entry, bestModeA.reason)
        }

        // Mode B: Linked-rail cross-handler pair (PRIMARY_ACCOUNT OUT EXPENSE)
        if (incomingRole == HandlerRole.PRIMARY_ACCOUNT &&
            signal.direction == TransactionDirection.OUT &&
            signal.kind == TransactionKind.EXPENSE
        ) {
            val incomingRail = signal.claims.paymentRail?.value
            val aliasMatched = sameDirPool.filter { entry ->
                val entryHandlerIds = buildSet {
                    add(entry.handlerId)
                    entry.evidences.forEach { add(it.handlerId) }
                }
                if (entry.kind != TransactionKind.EXPENSE ||
                    signal.handlerId in entryHandlerIds ||
                    entry.amount != signal.amount ||
                    !withinContinuousWindow(entry, signal, signalDateKey)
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
                entryRailMatchesIncoming || incomingRailMatchesEntry
            }

            val strictHits = aliasMatched.filter { entry ->
                val bothNotif = signal.channel == EvidenceChannel.ANDROID_NOTIFICATION &&
                    entry.evidences.any { it.channel == EvidenceChannel.ANDROID_NOTIFICATION } &&
                    entry.evidences.none { it.channel == EvidenceChannel.EMAIL }
                if (bothNotif) {
                    val delta = absTimeDeltaMs(entry.occurredAt, signal.occurredAt)
                    delta != null && delta <= MODE_B_WINDOW_MS
                } else {
                    entry.occurredDateKey == signalDateKey
                }
            }.sortedBy { absTimeDeltaMs(it.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE }

            if (strictHits.isNotEmpty()) {
                return ReconcileDecision.AutoMerge(strictHits.first(), "linked_rail_pair")
            }

            val nearMisses = aliasMatched.filter { entry ->
                val bothNotif = signal.channel == EvidenceChannel.ANDROID_NOTIFICATION &&
                    entry.evidences.any { it.channel == EvidenceChannel.ANDROID_NOTIFICATION } &&
                    entry.evidences.none { it.channel == EvidenceChannel.EMAIL }
                if (!bothNotif || entry.occurredDateKey != signalDateKey) return@filter false
                val delta = absTimeDeltaMs(entry.occurredAt, signal.occurredAt)
                delta != null && delta > MODE_B_WINDOW_MS && delta <= MODE_B_SUGGEST_WINDOW_MS
            }.sortedBy { absTimeDeltaMs(it.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE }

            if (nearMisses.isNotEmpty()) {
                return ReconcileDecision.SuggestMerge(nearMisses, "near_miss_linked_rail")
            }
        }

        // Mode B (Transfer legs): Cross-account opposite-direction TRANSFER pair (e.g., Jago OUT + GoPay IN)
        if (incomingRole == HandlerRole.PRIMARY_ACCOUNT && signal.kind == TransactionKind.TRANSFER) {
            val incomingRail = signal.claims.paymentRail?.value
            val aliasMatched = basePool.filter { entry ->
                val entryHandlerIds = buildSet {
                    add(entry.handlerId)
                    entry.evidences.forEach { add(it.handlerId) }
                }
                if (entry.kind != TransactionKind.TRANSFER ||
                    !hasOppositeDirectionForTransferLeg(entry, signal.direction) ||
                    signal.handlerId in entryHandlerIds ||
                    entry.amount != signal.amount ||
                    !withinContinuousWindow(entry, signal, signalDateKey)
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

                entryMatchesIncoming || incomingMatchesEntry
            }

            val strictHits = aliasMatched.filter { entry ->
                val hasEmail = signal.channel == EvidenceChannel.EMAIL ||
                    entry.evidences.any { it.channel == EvidenceChannel.EMAIL }
                if (hasEmail) {
                    entry.occurredDateKey == signalDateKey
                } else {
                    val delta = absTimeDeltaMs(entry.occurredAt, signal.occurredAt)
                    delta != null && delta <= MODE_B_WINDOW_MS
                }
            }.sortedBy { absTimeDeltaMs(it.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE }

            if (strictHits.isNotEmpty()) {
                return ReconcileDecision.AutoMerge(strictHits.first(), "linked_transfer_pair")
            }

            val nearMisses = aliasMatched.filter { entry ->
                val hasEmail = signal.channel == EvidenceChannel.EMAIL ||
                    entry.evidences.any { it.channel == EvidenceChannel.EMAIL }
                if (hasEmail || entry.occurredDateKey != signalDateKey) return@filter false
                val delta = absTimeDeltaMs(entry.occurredAt, signal.occurredAt)
                delta != null && delta > MODE_B_WINDOW_MS && delta <= MODE_B_SUGGEST_WINDOW_MS
            }.sortedBy { absTimeDeltaMs(it.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE }

            if (nearMisses.isNotEmpty()) {
                return ReconcileDecision.SuggestMerge(nearMisses, "near_miss_linked_transfer")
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
                return ReconcileDecision.AutoMerge(exactHit, "enrichment_receipt")
            }
            // Priority 2: bounded fee/voucher/tip tolerance with tight timestamp match
            val toleranceHits = modeCPool.filter { entry ->
                val maxDelta = max(5_000L, (entry.amount * 0.10).toLong())
                val amountOk = abs(entry.amount - signal.amount) <= maxDelta
                val deltaMs = absTimeDeltaMs(entry.occurredAt, signal.occurredAt)
                amountOk && deltaMs != null && deltaMs <= MODE_C_TOLERANCE_WINDOW_MS
            }.sortedBy { absTimeDeltaMs(it.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE }
            when {
                toleranceHits.size == 1 ->
                    return ReconcileDecision.AutoMerge(toleranceHits.first(), "enrichment_receipt")
                toleranceHits.size > 1 ->
                    return ReconcileDecision.SuggestMerge(toleranceHits, "ambiguous_enrichment_receipt")
            }
        }

        // Mode D: Manual-first + bank-later (auto-merge single unambiguous candidate, suggest when ambiguous)
        if (incomingRole == HandlerRole.PRIMARY_ACCOUNT) {
            val manualOnlyHits = sameDirPool.filter { entry ->
                entry.kind == signal.kind &&
                    entry.amount == signal.amount &&
                    entry.status == EntryStatus.ACTIVE &&
                    entry.evidences.isNotEmpty() &&
                    entry.evidences.all { it.channel == EvidenceChannel.MANUAL } &&
                    entry.occurredDateKey == signalDateKey &&
                    (absTimeDeltaMs(entry.occurredAt, signal.occurredAt)?.let { it <= MODE_D_WINDOW_MS } ?: false)
            }.sortedBy { absTimeDeltaMs(it.occurredAt, signal.occurredAt) ?: Long.MAX_VALUE }
            when {
                manualOnlyHits.size == 1 ->
                    return ReconcileDecision.AutoMerge(manualOnlyHits.first(), "manual_first_bind")
                manualOnlyHits.size > 1 ->
                    return ReconcileDecision.SuggestMerge(manualOnlyHits, "ambiguous_manual_bind")
            }
        }

        return ReconcileDecision.NoMatch
    }

    /**
     * Manual merge candidates for EntryDetailSheet: active entries within ±24h matching
     * amount (entry or any evidence) and compatible kind, excluding already-split pairs.
     */
    fun findManualMergeCandidates(
        target: UangmuEntry,
        entries: List<UangmuEntry>,
        exclusions: Set<Pair<String, String>> = emptySet()
    ): List<UangmuEntry> {
        if (target.status != EntryStatus.ACTIVE || target.isReconciliationAdjustment) return emptyList()
        val targetAmounts = buildSet {
            add(target.amount)
            target.evidences.forEach { add(it.amount) }
        }
        return entries
            .filter { other ->
                if (other.id == target.id || other.status != EntryStatus.ACTIVE || other.isReconciliationAdjustment) {
                    return@filter false
                }
                if (isPairExcluded(target, other, exclusions)) return@filter false
                val otherAmounts = buildSet {
                    add(other.amount)
                    other.evidences.forEach { add(it.amount) }
                }
                if (targetAmounts.intersect(otherAmounts).isEmpty()) return@filter false
                val compatibleKind = other.kind == target.kind ||
                    kindsCompatibleForModeA(target.direction, target.kind, other.kind)
                if (!compatibleKind) return@filter false
                val delta = absTimeDeltaMs(target.occurredAt, other.occurredAt) ?: return@filter false
                delta <= MANUAL_MERGE_WINDOW_MS
            }
            .sortedBy { absTimeDeltaMs(target.occurredAt, it.occurredAt) ?: Long.MAX_VALUE }
    }

    /**
     * Near-duplicate pairs for Balance Reconciliation Step 1 pre-triage:
     * active entries with same amount, compatible kind, and not excluded.
     * - Different handlers (or manual+bank): |Δt| <= 2h
     * - Same handler: |Δt| <= 10 min
     */
    fun findNearDuplicatePairs(
        entries: List<UangmuEntry>,
        sinceIso: String? = null,
        exclusions: Set<Pair<String, String>> = emptySet()
    ): List<Pair<UangmuEntry, UangmuEntry>> {
        val sinceMs = sinceIso?.let { IdrAndWib.parseIsoToEpochMs(it) }
        val active = entries.filter { it.status == EntryStatus.ACTIVE && !it.isReconciliationAdjustment }
            .sortedBy { it.occurredAt }
        val pairs = mutableListOf<Pair<UangmuEntry, UangmuEntry>>()
        for (i in active.indices) {
            val a = active[i]
            val aMs = IdrAndWib.parseIsoToEpochMs(a.occurredAt) ?: continue
            for (j in i + 1 until active.size) {
                val b = active[j]
                val bMs = IdrAndWib.parseIsoToEpochMs(b.occurredAt) ?: continue
                val deltaMs = bMs - aMs
                if (deltaMs > MODE_B_SUGGEST_WINDOW_MS) break
                if (sinceMs != null && aMs < sinceMs && bMs < sinceMs) continue
                if (a.amount != b.amount) continue
                val compatibleKind = a.kind == b.kind ||
                    kindsCompatibleForModeA(a.direction, a.kind, b.kind)
                if (!compatibleKind) continue
                val differentHandlers = a.handlerId != b.handlerId ||
                    (a.evidences.all { it.channel == EvidenceChannel.MANUAL } != b.evidences.all { it.channel == EvidenceChannel.MANUAL })
                if (!differentHandlers && deltaMs > MODE_B_WINDOW_MS) continue
                if (isPairExcluded(a, b, exclusions)) continue
                pairs.add(a to b)
            }
        }
        return pairs
    }
}
