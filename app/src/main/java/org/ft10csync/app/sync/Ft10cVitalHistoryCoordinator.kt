package org.ft10csync.app.sync

import org.ft10csync.app.protocol.Ft10cVitalHistoryEvent
import org.ft10csync.app.protocol.Ft10cVitalHistoryParser
import org.ft10csync.app.protocol.Ft10cHrHistoryRecord
import org.ft10csync.app.protocol.Ft10cBpHistoryRecord

/** Owns one untagged offline HR/BP stream at a time; it does not perform BLE or DB I/O. */
internal class Ft10cVitalHistoryCoordinator {
    enum class Stream { HR, BP }
    enum class RequestDecision { READY, ALREADY_ACTIVE, BLOCKED_UNTIL_RECONNECT }
    sealed class PacketResult {
        data class Record(val stream: Stream, val value: Any, val count: Int) : PacketResult()
        data class Completed(val stream: Stream, val records: List<Any>, val trailingByte: Int?, val valid: Boolean) : PacketResult()
        data class Invalid(val stream: Stream, val reason: String) : PacketResult()
        data class Ignored(val reason: String) : PacketResult()
    }
    data class Timeout(val stream: Stream, val stagedCount: Int)

    private var active: Stream? = null
    private var count = 0
    private val records = mutableListOf<Any>()
    private var invalid = false
    private var blockedUntilReconnect = false

    val activeStream: Stream? get() = active
    val isActive: Boolean get() = active != null
    val isBlockedUntilReconnect: Boolean get() = blockedUntilReconnect

    fun requestDecision(): RequestDecision = when {
        blockedUntilReconnect -> RequestDecision.BLOCKED_UNTIL_RECONNECT
        active != null -> RequestDecision.ALREADY_ACTIVE
        else -> RequestDecision.READY
    }

    fun begin(stream: Stream): Boolean {
        if (requestDecision() != RequestDecision.READY) return false
        active = stream
        count = 0
        records.clear()
        invalid = false
        return true
    }

    fun accept(payload: ByteArray): PacketResult {
        val stream = active ?: return PacketResult.Ignored("no active vital-history stream")
        val event = when (stream) {
            Stream.HR -> Ft10cVitalHistoryParser.parseHr(payload)
            Stream.BP -> Ft10cVitalHistoryParser.parseBp(payload)
        }
        return when (event) {
            is Ft10cVitalHistoryEvent.HrRecord -> if (stream == Stream.HR) {
                count++; records.add(event.value); PacketResult.Record(stream, event.value, count)
            } else invalidResult(stream, "HR record received during BP stream")
            is Ft10cVitalHistoryEvent.BpRecord -> if (stream == Stream.BP) {
                count++; records.add(event.value); PacketResult.Record(stream, event.value, count)
            } else invalidResult(stream, "BP record received during HR stream")
            is Ft10cVitalHistoryEvent.End -> if ((event.type == Ft10cVitalHistoryEvent.End.Type.HR && stream == Stream.HR) ||
                (event.type == Ft10cVitalHistoryEvent.End.Type.BP && stream == Stream.BP)) {
                val result = PacketResult.Completed(stream, records.toList(), event.trailingByte, valid = !invalid)
                clearSession()
                result
            } else invalidResult(stream, "end marker does not match active stream")
            is Ft10cVitalHistoryEvent.Invalid -> invalidResult(stream, event.reason)
        }
    }

    fun onTimeout(): Timeout? {
        val stream = active ?: return null
        val timeout = Timeout(stream, count)
        clearSession()
        blockedUntilReconnect = true
        return timeout
    }

    fun onDisconnected() = clearSession()
    fun onConnected() { clearSession(); blockedUntilReconnect = false }

    private fun invalidResult(stream: Stream, reason: String): PacketResult.Invalid {
        invalid = true
        return PacketResult.Invalid(stream, reason)
    }
    private fun clearSession() { active = null; count = 0; records.clear(); invalid = false }

    companion object { const val DEFAULT_TIMEOUT_MS = 45_000L }
}
