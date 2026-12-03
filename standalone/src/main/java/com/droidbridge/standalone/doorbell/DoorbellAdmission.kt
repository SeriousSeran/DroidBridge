package com.droidbridge.standalone.doorbell

/** Only metadata that has already been obtained from a verified direct-chat notification. */
internal data class DoorbellArrival(
    val packageName: String,
    val chatId: String?,
    val messageId: String?,
    val messageAtMillis: Long,
    val directIncoming: Boolean,
    val summary: Boolean,
)

internal data class DoorbellTime(val wallMillis: Long, val elapsedMillis: Long, val bootCount: Int)

internal data class DoorbellWindow(val started: DoorbellTime) {
    fun accepts(time: DoorbellTime): Boolean =
        started.bootCount == time.bootCount &&
            time.elapsedMillis - started.elapsedMillis in 0 until ARM_WINDOW_MILLIS &&
            time.wallMillis - started.wallMillis in 0 until ARM_WINDOW_MILLIS
}

internal enum class DoorbellDelivery { Pending, Delivered, Failed, Uncertain, Reviewed }

internal data class DoorbellClaim(val eventId: String, val acceptedAtMillis: Long, val delivery: DoorbellDelivery)

internal data class DoorbellState(
    val window: DoorbellWindow? = null,
    val lastClaim: DoorbellClaim? = null,
    val recentEvents: Map<String, Long> = emptyMap(),
)

internal interface DoorbellJournal {
    fun read(): DoorbellState

    /** Success means the update is durable, including across Runtime process death. */
    fun write(state: DoorbellState): Boolean
}

internal const val ARM_WINDOW_MILLIS = 10 * 60 * 1000L
private const val FRESHNESS_MILLIS = 60 * 1000L

/**
 * Owned by the Runtime process. Serialize every update through one instance. An accepted claim
 * consumes the arm window immediately. Pending on recovery is uncertain and needs local review.
 */
internal class DoorbellAdmission(private val journal: DoorbellJournal) {
    @Synchronized
    fun recover(): Boolean {
        val state = journal.read()
        val claim = state.lastClaim ?: return true
        if (claim.delivery != DoorbellDelivery.Pending) return true
        return journal.write(state.copy(window = null, lastClaim = claim.copy(delivery = DoorbellDelivery.Uncertain)))
    }

    @Synchronized
    fun arm(now: DoorbellTime): Boolean {
        val state = journal.read()
        val delivery = state.lastClaim?.delivery
        if (now.wallMillis < (state.lastClaim?.acceptedAtMillis ?: 0)) return false
        if (now.bootCount < 0 || delivery == DoorbellDelivery.Pending || delivery == DoorbellDelivery.Uncertain) {
            return false
        }
        return journal.write(state.copy(window = DoorbellWindow(now)))
    }

    @Synchronized
    fun disarm(): Boolean {
        val state = journal.read()
        return state.window == null || journal.write(state.copy(window = null))
    }

    @Synchronized
    fun claim(arrival: DoorbellArrival, enrolledChats: Set<String>, now: DoorbellTime): DoorbellClaim? {
        val state = journal.read()
        val window = state.window?.takeIf { it.accepts(now) } ?: return null
        val chatId = arrival.chatId?.takeIf { it.isNotBlank() && it in enrolledChats } ?: return null
        val messageId = arrival.messageId?.takeIf { it.isNotBlank() } ?: return null
        if (arrival.packageName != "com.whatsapp" || !arrival.directIncoming || arrival.summary ||
            arrival.messageAtMillis !in window.started.wallMillis..now.wallMillis ||
            now.wallMillis - arrival.messageAtMillis >= FRESHNESS_MILLIS
        ) return null

        // Length-prefix the verified chat ID so message IDs cannot collide across chats.
        val eventId = "${chatId.length}:$chatId$messageId"
        val recent = state.recentEvents.filterValues { it > now.wallMillis - FRESHNESS_MILLIS }
        if (eventId in recent || recent.size >= 256) return null
        val claim = DoorbellClaim(eventId, now.wallMillis, DoorbellDelivery.Pending)
        val updated = state.copy(window = null, lastClaim = claim, recentEvents = recent + (eventId to arrival.messageAtMillis))
        return claim.takeIf { journal.write(updated) }
    }

    @Synchronized
    fun settle(claim: DoorbellClaim, delivery: DoorbellDelivery): Boolean {
        require(delivery != DoorbellDelivery.Pending && delivery != DoorbellDelivery.Reviewed)
        val state = journal.read()
        return state.lastClaim == claim && claim.delivery == DoorbellDelivery.Pending &&
            journal.write(state.copy(lastClaim = claim.copy(delivery = delivery)))
    }

    @Synchronized
    fun acknowledgeUncertain(): Boolean {
        val state = journal.read()
        val claim = state.lastClaim?.takeIf { it.delivery == DoorbellDelivery.Uncertain } ?: return false
        return journal.write(state.copy(lastClaim = claim.copy(delivery = DoorbellDelivery.Reviewed), window = null))
    }
}
