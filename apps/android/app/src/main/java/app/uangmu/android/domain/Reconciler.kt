package app.uangmu.android.domain

object Reconciler {
    private val IGNORED_TOKENS = setOf(
        "pt", "cv", "tbk", "ud", "toko", "warung",
        "payment", "pembayaran", "qris", "to", "ke",
        "dari", "from", "the", "and", "dan", "di"
    )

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
        if (shorter.length >= 4 && longer.contains(shorter)) return true

        val tokensA = meaningfulTokens(a)
        val tokensB = meaningfulTokens(b)
        if (tokensA.isEmpty() || tokensB.isEmpty()) return false

        val intersection = tokensA.count { it in tokensB }
        val union = tokensA.size + tokensB.size - intersection
        val jaccard = if (union > 0) intersection.toDouble() / union.toDouble() else 0.0
        return jaccard >= 0.6 || intersection >= 2
    }

    data class MatchResult(val entry: SpendingEntry, val reason: String)

    /**
     * Non-timing-based 1-to-1 attribute fingerprint reconciliation.
     * - Matches only same cycle, handler, direction, kind, and exact amount.
     * - Never merges two evidences from the same channel.
     * - Priority 1: exact externalTxId match.
     * - Priority 2: normalized merchant similarity match.
     */
    fun findMatchingEntry(
        cycleId: String,
        signal: ParsedSignal,
        existingEntries: List<SpendingEntry>
    ): MatchResult? {
        val candidates = existingEntries
            .filter { entry ->
                entry.cycleId == cycleId &&
                    entry.handlerId == signal.handlerId &&
                    entry.direction == signal.direction &&
                    entry.kind == signal.kind &&
                    entry.amount == signal.amount &&
                    entry.evidences.none { it.channel == signal.channel }
            }
            .sortedBy { it.createdAt }

        val incomingRef = signal.externalTxId?.trim()?.lowercase().orEmpty()
        if (incomingRef.isNotEmpty()) {
            for (candidate in candidates) {
                val candidateRef = candidate.externalTxId?.trim()?.lowercase().orEmpty()
                if (candidateRef == incomingRef ||
                    candidate.evidences.any { it.externalTxId?.trim()?.lowercase() == incomingRef }
                ) {
                    return MatchResult(candidate, "external_tx_id")
                }
            }
        }

        for (candidate in candidates) {
            if (merchantsMatch(signal.merchant, candidate.merchant) ||
                candidate.evidences.any { merchantsMatch(signal.merchant, it.merchant) }
            ) {
                return MatchResult(candidate, "attribute_fingerprint")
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
