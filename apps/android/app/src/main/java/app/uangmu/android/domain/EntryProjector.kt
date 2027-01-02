package app.uangmu.android.domain

/**
 * Pure-Kotlin JSON codec for [EvidenceClaims] so unit tests and Android runtime
 * share identical serialization with zero external dependencies.
 */
object ClaimsCodec {
    private fun escapeJson(value: String): String = buildString(value.length + 8) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> {
                    if (ch.code < 0x20) {
                        append("\\u")
                        append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        append(ch)
                    }
                }
            }
        }
    }

    fun encode(claims: EvidenceClaims): String {
        val parts = mutableListOf<String>()
        fun addLong(key: String, claim: FieldClaim<Long>?) {
            if (claim != null) {
                parts.add("\"$key\":{\"v\":${claim.value},\"p\":${claim.priority}}")
            }
        }
        fun addString(key: String, claim: FieldClaim<String>?) {
            if (claim != null) {
                parts.add("\"$key\":{\"v\":\"${escapeJson(claim.value)}\",\"p\":${claim.priority}}")
            }
        }

        addLong("amount", claims.amount)
        addString("occurredAt", claims.occurredAt)
        addString("what", claims.what)
        addString("paymentRail", claims.paymentRail)
        addString("sourcePocket", claims.sourcePocket)
        addString("destinationPocket", claims.destinationPocket)
        addString("externalTxId", claims.externalTxId)
        addString("merchantPan", claims.merchantPan)
        addString("terminalId", claims.terminalId)
        addString("acquirer", claims.acquirer)
        addString("merchantLocation", claims.merchantLocation)
        addLong("tipAmount", claims.tipAmount)
        addString("note", claims.note)
        addString("kind", claims.kind)
        addString("direction", claims.direction)

        return "{${parts.joinToString(",")}}"
    }

    fun decode(json: String?): EvidenceClaims {
        if (json.isNullOrBlank()) return EvidenceClaims()
        return try {
            val parser = MiniJsonParser(json)
            val root = parser.parseObject() ?: return EvidenceClaims()

            fun getLong(key: String): FieldClaim<Long>? {
                val obj = root[key] as? Map<*, *> ?: return null
                val v = (obj["v"] as? Number)?.toLong() ?: return null
                val p = (obj["p"] as? Number)?.toInt() ?: return null
                return FieldClaim(v, p)
            }

            fun getString(key: String): FieldClaim<String>? {
                val obj = root[key] as? Map<*, *> ?: return null
                val v = obj["v"] as? String ?: return null
                val p = (obj["p"] as? Number)?.toInt() ?: return null
                return FieldClaim(v, p)
            }

            EvidenceClaims(
                amount = getLong("amount"),
                occurredAt = getString("occurredAt"),
                what = getString("what"),
                paymentRail = getString("paymentRail"),
                sourcePocket = getString("sourcePocket"),
                destinationPocket = getString("destinationPocket"),
                externalTxId = getString("externalTxId"),
                merchantPan = getString("merchantPan"),
                terminalId = getString("terminalId"),
                acquirer = getString("acquirer"),
                merchantLocation = getString("merchantLocation"),
                tipAmount = getLong("tipAmount"),
                note = getString("note"),
                kind = getString("kind"),
                direction = getString("direction")
            )
        } catch (_: Exception) {
            EvidenceClaims()
        }
    }

    private class MiniJsonParser(private val input: String) {
        private var pos = 0

        private fun skipWs() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        fun parseObject(): Map<String, Any?>? {
            skipWs()
            if (pos >= input.length || input[pos] != '{') return null
            pos++
            val map = linkedMapOf<String, Any?>()
            skipWs()
            if (pos < input.length && input[pos] == '}') {
                pos++
                return map
            }
            while (pos < input.length) {
                skipWs()
                val key = parseString() ?: return null
                skipWs()
                if (pos >= input.length || input[pos] != ':') return null
                pos++
                skipWs()
                val value = parseValue()
                map[key] = value
                skipWs()
                if (pos >= input.length) return null
                when (input[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun parseValue(): Any? {
            skipWs()
            if (pos >= input.length) return null
            return when (input[pos]) {
                '"' -> parseString()
                '{' -> parseObject()
                'n' -> {
                    if (input.startsWith("null", pos)) {
                        pos += 4
                        null
                    } else null
                }
                '-', in '0'..'9' -> parseLong()
                else -> null
            }
        }

        private fun parseString(): String? {
            skipWs()
            if (pos >= input.length || input[pos] != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) return null
                        when (val esc = input[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (pos + 4 > input.length) return null
                                val hex = input.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        private fun parseLong(): Long? {
            val start = pos
            if (pos < input.length && input[pos] == '-') pos++
            while (pos < input.length && input[pos] in '0'..'9') pos++
            return if (pos > start) input.substring(start, pos).toLongOrNull() else null
        }
    }
}

/**
 * Pure, handler-agnostic projector that materializes a [UangmuEntry]
 * from its attached [EntryEvidence] rows using per-field integer priorities.
 */
object EntryProjector {
    fun fallbackClaimsFor(ev: EntryEvidence): EvidenceClaims {
        if (!ev.claims.isEmpty()) return ev.claims
        return when (ev.channel) {
            EvidenceChannel.MANUAL -> EvidenceClaims(
                amount = FieldClaim(ev.amount, FieldPriority.USER_EXPLICIT),
                occurredAt = FieldClaim(ev.occurredAt, FieldPriority.NOTIF_TIMESTAMP),
                what = if (ev.merchant.isNotBlank()) FieldClaim(ev.merchant, FieldPriority.USER_EXPLICIT) else null,
                externalTxId = ev.externalTxId?.takeIf { it.isNotBlank() }?.let { FieldClaim(it, FieldPriority.USER_EXPLICIT) }
            )
            EvidenceChannel.EMAIL -> EvidenceClaims(
                amount = FieldClaim(ev.amount, FieldPriority.BANK_RECEIPT_FACT),
                occurredAt = FieldClaim(ev.occurredAt, FieldPriority.BANK_RECEIPT_FACT),
                what = if (ev.merchant.isNotBlank()) FieldClaim(ev.merchant, FieldPriority.BANK_RECEIPT_FACT) else null,
                externalTxId = ev.externalTxId?.takeIf { it.isNotBlank() }?.let { FieldClaim(it, FieldPriority.BANK_RECEIPT_FACT) }
            )
            EvidenceChannel.ANDROID_NOTIFICATION -> EvidenceClaims(
                amount = FieldClaim(ev.amount, FieldPriority.BANK_NOTIF_AMOUNT),
                occurredAt = FieldClaim(ev.occurredAt, FieldPriority.NOTIF_TIMESTAMP),
                what = if (ev.merchant.isNotBlank()) FieldClaim(ev.merchant, FieldPriority.NOTIF_FACT) else null,
                externalTxId = ev.externalTxId?.takeIf { it.isNotBlank() }?.let { FieldClaim(it, FieldPriority.NOTIF_FACT) }
            )
        }
    }

    private fun <T> pickBest(
        candidates: List<Pair<EntryEvidence, FieldClaim<T>>>,
        lengthOf: ((T) -> Int)? = null
    ): FieldClaim<T>? {
        if (candidates.isEmpty()) return null
        return candidates.maxWith(
            compareBy<Pair<EntryEvidence, FieldClaim<T>>>(
                { it.second.priority },
                { it.first.createdAt },
                { if (lengthOf != null) lengthOf(it.second.value) else 0 }
            )
        ).second
    }

    fun project(base: UangmuEntry, evidences: List<EntryEvidence>): UangmuEntry {
        if (evidences.isEmpty()) return base.copy(evidences = emptyList())

        val resolved = evidences.map { it to fallbackClaimsFor(it) }

        val bestAmount = pickBest(resolved.mapNotNull { (ev, c) -> c.amount?.let { ev to it } })
        val bestOccurredAt = pickBest(resolved.mapNotNull { (ev, c) -> c.occurredAt?.let { ev to it } }) { it.length }
        val bestWhat = pickBest(resolved.mapNotNull { (ev, c) -> c.what?.let { ev to it } }) { it.trim().length }
        val bestExternalTxId = pickBest(resolved.mapNotNull { (ev, c) -> c.externalTxId?.let { ev to it } }) { it.length }
        val bestNote = pickBest(resolved.mapNotNull { (ev, c) -> c.note?.let { ev to it } }) { it.length }
        val bestPaymentRail = pickBest(resolved.mapNotNull { (ev, c) -> c.paymentRail?.let { ev to it } }) { it.length }
        val bestSourcePocket = pickBest(resolved.mapNotNull { (ev, c) -> c.sourcePocket?.let { ev to it } }) { it.length }
        val bestDestinationPocket = pickBest(resolved.mapNotNull { (ev, c) -> c.destinationPocket?.let { ev to it } }) { it.length }
        val bestKind = pickBest(resolved.mapNotNull { (ev, c) -> c.kind?.let { ev to it } })
        val bestDirection = pickBest(resolved.mapNotNull { (ev, c) -> c.direction?.let { ev to it } })

        val occurredAt = bestOccurredAt?.value?.takeIf { it.isNotBlank() } ?: base.occurredAt
        val merchant = bestWhat?.value?.takeIf { it.isNotBlank() } ?: base.merchant
        val amount = bestAmount?.value ?: base.amount
        val whatPriority = bestWhat?.priority ?: base.whatPriority
        val kind = bestKind?.value?.let(TransactionKind::fromValue) ?: base.kind
        val rawDirection = bestDirection?.value?.let(TransactionDirection::fromValue) ?: base.direction
        val direction = if (
            kind == TransactionKind.TRANSFER &&
            bestDirection?.priority != FieldPriority.USER_EXPLICIT
        ) {
            val nonManualDirClaims = resolved.mapNotNull { (ev, c) ->
                if (ev.channel != EvidenceChannel.MANUAL) {
                    c.direction?.value?.let { ev.handlerId to TransactionDirection.fromValue(it) }
                } else null
            }
            val distinctHandlers = nonManualDirClaims.map { it.first }.toSet()
            val hasOut = nonManualDirClaims.any { it.second == TransactionDirection.OUT }
            val hasIn = nonManualDirClaims.any { it.second == TransactionDirection.IN }
            if (distinctHandlers.size >= 2 && hasOut && hasIn) {
                TransactionDirection.OUT
            } else {
                rawDirection
            }
        } else {
            rawDirection
        }

        return base.copy(
            direction = direction,
            kind = kind,
            amount = amount,
            merchant = merchant,
            occurredAt = occurredAt,
            occurredDateKey = IdrAndWib.getWibDateKey(occurredAt),
            externalTxId = bestExternalTxId?.value,
            note = bestNote?.value?.takeIf { it.isNotBlank() },
            paymentRail = bestPaymentRail?.value?.takeIf { it.isNotBlank() },
            sourcePocket = bestSourcePocket?.value?.takeIf { it.isNotBlank() },
            destinationPocket = bestDestinationPocket?.value?.takeIf { it.isNotBlank() },
            whatPriority = whatPriority,
            userEdited = evidences.any { it.channel == EvidenceChannel.MANUAL },
            evidences = evidences
        )
    }
}
