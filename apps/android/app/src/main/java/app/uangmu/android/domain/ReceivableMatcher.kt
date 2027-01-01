package app.uangmu.android.domain

import kotlin.math.max

data class ReceivableMatch(
    val receivable: ReceivableRecord,
    val isExact: Boolean,
    val divisorHint: Int?
)

object ReceivableMatcher {
    /**
     * Splits [totalAmount] equally among [peopleCount] people (including the user).
     * Any integer rounding remainder stays on the user's share so the invariant
     * `myShare + friendShares.sum() == totalAmount` always holds.
     */
    fun computeEqualSplit(totalAmount: Long, peopleCount: Int): Pair<Long, List<Long>> {
        val safeTotal = max(0L, totalAmount)
        val safePeople = max(2, peopleCount)
        val perFriend = safeTotal / safePeople
        val friendCount = safePeople - 1
        val friendShares = List(friendCount) { perFriend }
        val myShare = safeTotal - (perFriend * friendCount)
        return myShare to friendShares
    }

    /**
     * Matches an incoming transfer amount against open [activeReceivables].
     * Priority: exact remaining match, then exact-divisor partial match (e.g. 1/3), then oldest.
     */
    fun findCandidates(
        incomingAmount: Long,
        activeReceivables: List<ReceivableRecord>
    ): List<ReceivableMatch> {
        if (incomingAmount <= 0L) return emptyList()
        return activeReceivables
            .filter { it.status == ReceivableStatus.ACTIVE && incomingAmount <= it.remainingAmount }
            .map { r ->
                val rem = r.remainingAmount
                val isExact = incomingAmount == rem
                val divisor = if (!isExact && rem % incomingAmount == 0L) {
                    (rem / incomingAmount).toInt()
                } else null
                ReceivableMatch(r, isExact, divisor)
            }
            .sortedWith(
                compareByDescending<ReceivableMatch> { it.isExact }
                    .thenByDescending { it.divisorHint != null }
                    .thenBy { it.receivable.createdAt }
            )
    }
}
