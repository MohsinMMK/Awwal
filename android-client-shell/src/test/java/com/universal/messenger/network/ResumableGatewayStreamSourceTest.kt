package com.universal.messenger.network

import com.universal.messenger.model.FrameType
import io.ktor.sse.ServerSentEvent
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WHATWG SSE reconnect semantics one level above Ktor, driven by a scripted connector. */
class ResumableGatewayStreamSourceTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val streamId = "str_AAAAAAAAAAAAAAAAAAAAAA"

    private class FakeObserver : ConnectivityObserver {
        val flow = MutableStateFlow(NetworkStatus.Unknown.copy(networkHandle = 1L))
        override val status: StateFlow<NetworkStatus> = flow
    }

    private class ScriptedConnector(
        private val scripts: List<suspend (SseConnectionSink) -> SseConnectionEnd>
    ) : SseConnector {
        val lastEventIds = mutableListOf<String?>()
        override suspend fun connect(lastEventId: String?, sink: SseConnectionSink): SseConnectionEnd {
            lastEventIds += lastEventId
            val script = scripts.getOrElse(lastEventIds.size - 1) { scripts.last() }
            return script(sink)
        }
    }

    private fun text(seq: Int?, value: String, stream: String = streamId) = ServerSentEvent(
        data = """{"type":"TEXT_FRAME","timestamp":"","payload":{"text":"$value"}}""",
        id = seq?.let { "$stream:$it" }
    )

    private fun thought(seq: Int, category: String, state: String) = ServerSentEvent(
        data = """{"type":"THOUGHT_FRAME","timestamp":"","payload":{"category":"$category","state":"$state","activity":"x","thought":"y"}}""",
        id = "$streamId:$seq"
    )

    private fun frames(vararg events: ServerSentEvent, end: SseConnectionEnd = SseConnectionEnd.Closed):
        suspend (SseConnectionSink) -> SseConnectionEnd = { sink ->
            sink.onOpen(200, streamId, null)
            events.forEach { sink.onEvent(it) }
            end
        }

    private fun end(value: SseConnectionEnd): suspend (SseConnectionSink) -> SseConnectionEnd = { value }

    private val sleeps = mutableListOf<Long>()

    private fun TestScope.source(
        connector: SseConnector,
        resumeEnabled: Boolean = true,
        observer: ConnectivityObserver = FakeObserver(),
        jitter: Long = 0,
        sleep: (suspend (Long) -> Unit)? = null
    ) = ResumableGatewayStreamSource(
        connector = connector,
        json = json,
        resumeEnabled = resumeEnabled,
        connectivity = observer,
        policy = StreamResumePolicy(jitterMillis = jitter),
        nowMillis = { testScheduler.currentTime },
        sleep = sleep ?: { sleeps += it },
        random = Random(42)
    )

    private fun List<GatewayStreamEvent>.texts() = filterIsInstance<GatewayStreamEvent.Frame>()
        .filter { it.frame.type == FrameType.TEXT_FRAME }
        .map { it.frame.payload["text"]!!.jsonPrimitive.content }

    @Test
    fun resumeDeliversEveryFrameExactlyOnceWithLastEventId() = runTest {
        val connector = ScriptedConnector(
            listOf(
                frames(text(1, "a"), text(2, "b"), text(3, "c")),
                frames(text(3, "c"), text(4, "d"), text(5, "e"), thought(6, "run", "SUCCESS"))
            )
        )
        val events = source(connector).events().toList()
        assertEquals(listOf("a", "b", "c", "d", "e"), events.texts())
        assertEquals(1, events.count { it is GatewayStreamEvent.Frame && it.frame.type == FrameType.THOUGHT_FRAME })
        assertEquals(listOf(null, "$streamId:3"), connector.lastEventIds)
        assertTrue(events.any { it is GatewayStreamEvent.Connected && it.resumed })
    }

    @Test
    fun retryFieldSetsTheReconnectionTimeWithinClamps() = runTest {
        suspend fun firstDelayFor(retry: Long, jitter: Long): Long {
            sleeps.clear()
            val connector = ScriptedConnector(
                listOf(
                    frames(ServerSentEvent(retry = retry), text(1, "a")),
                    end(SseConnectionEnd.NoContent("complete"))
                )
            )
            source(connector, jitter = jitter).events().toList()
            return sleeps.single()
        }
        val withJitter = firstDelayFor(1_500, jitter = 500)
        assertTrue("delay $withJitter", withJitter in 1_500L until 2_000L)
        assertEquals(1_000L, firstDelayFor(0, jitter = 0))
        assertEquals(30_000L, firstDelayFor(999_999, jitter = 0))
    }

    @Test
    fun noContentOutcomes() = runTest {
        suspend fun run(status: String?): Throwable? {
            val connector = ScriptedConnector(listOf(frames(text(1, "a")), end(SseConnectionEnd.NoContent(status))))
            return runCatching { source(connector).events().toList() }.exceptionOrNull()
        }
        assertNull(run("complete"))
        assertNull(run(null))
        assertEquals(ResumeStatus.GAP, (run("gap") as StreamResumeUnavailableException).status)
        assertEquals(ResumeStatus.EXPIRED, (run("expired") as StreamResumeUnavailableException).status)
        assertEquals(ResumeStatus.UNKNOWN, (run("unknown") as StreamResumeUnavailableException).status)
    }

    @Test
    fun noContentOnTheFirstRequestMeansTheGatewayAlreadyRanIt() = runTest {
        // T1: a fresh POST reusing a clientRequestId whose run is a tombstone (expired) or lost
        // its first frames (gap) gets 204. That is "already handled", never a reason to resend.
        for (status in listOf("expired", "gap")) {
            val connector = ScriptedConnector(listOf(end(SseConnectionEnd.NoContent(status))))
            val error = runCatching { source(connector).events().toList() }.exceptionOrNull()
            val unavailable = error as StreamResumeUnavailableException
            assertTrue("$status on the first connect is already handled", unavailable.requestAlreadyHandled)
            assertTrue(error.isStreamRequestAlreadyHandled())
            assertTrue(IllegalStateException("wrapped", error).isStreamRequestAlreadyHandled())
            assertEquals("no automatic resend", 1, connector.lastEventIds.size)
        }
        // The same 204 on a resume is an ordinary replay failure.
        val resumed = ScriptedConnector(listOf(frames(text(1, "a")), end(SseConnectionEnd.NoContent("expired"))))
        val error = runCatching { source(resumed).events().toList() }.exceptionOrNull()
        assertFalse((error as StreamResumeUnavailableException).requestAlreadyHandled)
        assertFalse(java.io.IOException("other").isStreamRequestAlreadyHandled())
    }

    @Test
    fun cancelledDeliveryLeavesTheResumeCursorOnTheLastDeliveredFrame() = runTest {
        val observer = FakeObserver()
        val collectorBusy = CompletableDeferred<Unit>()
        val connector = ScriptedConnector(
            listOf(
                { sink ->
                    sink.onOpen(200, streamId, null)
                    sink.onEvent(text(1, "a"))
                    // The collector is still busy with "a", so this send() suspends.
                    sink.onEvent(text(2, "b"))
                    awaitCancellation()
                },
                frames(text(2, "b"), thought(3, "run", "SUCCESS"))
            )
        )
        val texts = mutableListOf<String>()
        val job = backgroundScope.launch {
            source(connector, observer = observer).events()
                .buffer(Channel.RENDEZVOUS)
                .collect { event ->
                    if (event is GatewayStreamEvent.Frame && event.frame.type == FrameType.TEXT_FRAME) {
                        texts += event.frame.payload["text"]!!.jsonPrimitive.content
                        if (texts.size == 1) collectorBusy.await()
                    }
                }
        }
        runCurrent()
        assertEquals(listOf("a"), texts)
        // The default network changes while send("b") is suspended: the connection is cancelled.
        observer.flow.value = NetworkStatus.Unknown.copy(networkHandle = 7L)
        runCurrent()
        collectorBusy.complete(Unit)
        runCurrent()
        job.join()
        assertEquals("resume from the last delivered frame", listOf(null, "$streamId:1"), connector.lastEventIds)
        assertEquals("no frame is lost", listOf("a", "b"), texts)
    }

    @Test
    fun legacyFramesWithoutIdsNeverReconnect() = runTest {
        val connector = ScriptedConnector(listOf(frames(text(null, "a"), text(null, "b"))))
        val events = source(connector).events().toList()
        assertEquals(listOf("a", "b"), events.texts())
        assertEquals(1, connector.lastEventIds.size)
    }

    @Test
    fun resumeDisabledNeverReconnects() = runTest {
        val connector = ScriptedConnector(listOf(frames(text(1, "a"))))
        source(connector, resumeEnabled = false).events().toList()
        assertEquals(1, connector.lastEventIds.size)
    }

    @Test
    fun failedConnectionsAreClassified() = runTest {
        val authError = IllegalStateException("401")
        val authConnector = ScriptedConnector(
            listOf(frames(text(1, "a")), end(SseConnectionEnd.Failed(401, null, authError)))
        )
        assertSameFailure(authError, runCatching { source(authConnector).events().toList() }.exceptionOrNull())
        assertEquals(2, authConnector.lastEventIds.size)

        val invalid = ScriptedConnector(
            listOf(frames(text(1, "a")), end(SseConnectionEnd.Failed(400, null, IllegalStateException(), "LAST_EVENT_ID_INVALID")))
        )
        val invalidError = runCatching { source(invalid).events().toList() }.exceptionOrNull()
        assertEquals(ResumeStatus.INVALID, (invalidError as StreamResumeUnavailableException).status)

        val busy = ScriptedConnector(
            listOf(
                frames(text(1, "a")),
                end(SseConnectionEnd.Failed(409, null, IllegalStateException())),
                end(SseConnectionEnd.NoContent("complete"))
            )
        )
        source(busy).events().toList()
        assertEquals(3, busy.lastEventIds.size)

        sleeps.clear()
        val limited = ScriptedConnector(
            listOf(
                frames(text(1, "a")),
                end(SseConnectionEnd.Failed(429, 5_000, IllegalStateException())),
                end(SseConnectionEnd.NoContent("complete"))
            )
        )
        val limitedEvents = source(limited).events().toList()
        assertTrue("429 waits for Retry-After: $sleeps", sleeps[1] >= 5_000L)
        assertTrue(limitedEvents.any { it is GatewayStreamEvent.Reconnecting && it.reason == DropReason.RATE_LIMITED })

        val conflictError = IllegalStateException("422")
        val conflict = ScriptedConnector(listOf(end(SseConnectionEnd.Failed(422, null, conflictError, "CLIENT_REQUEST_ID_CONFLICT"))))
        assertSameFailure(conflictError, runCatching { source(conflict).events().toList() }.exceptionOrNull())
        assertEquals(1, conflict.lastEventIds.size)

        val early = java.io.IOException("reset before any frame")
        val beforeAnyId = ScriptedConnector(listOf(end(SseConnectionEnd.Failed(null, null, early))))
        assertSameFailure(early, runCatching { source(beforeAnyId).events().toList() }.exceptionOrNull())
        assertEquals(1, beforeAnyId.lastEventIds.size)
    }

    /** Coroutine stack-trace recovery may copy the exception; compare type and message. */
    private fun assertSameFailure(expected: Throwable, actual: Throwable?) {
        assertEquals(expected::class, actual?.let { it::class })
        assertEquals(expected.message, actual?.message)
    }

    @Test
    fun attemptsAreBoundedPerDrop() = runTest {
        val connector = ScriptedConnector(listOf(frames(text(1, "a")), frames()))
        val collected = mutableListOf<GatewayStreamEvent>()
        val error = runCatching { source(connector).events().collect { collected += it } }.exceptionOrNull()
        assertEquals(ResumeStatus.EXPIRED, (error as StreamResumeUnavailableException).status)
        assertEquals(
            (1..6).toList(),
            collected.filterIsInstance<GatewayStreamEvent.Reconnecting>().map { it.attempt }
        )
        assertEquals(7, connector.lastEventIds.size)
    }

    @Test
    fun waitsForTheNetworkWithoutSpendingAttempts() = runTest {
        val observer = FakeObserver()
        val connector = ScriptedConnector(
            listOf(
                { sink ->
                    sink.onOpen(200, streamId, null)
                    sink.onEvent(text(1, "a"))
                    observer.flow.value = NetworkStatus.Disconnected
                    SseConnectionEnd.Closed
                },
                end(SseConnectionEnd.NoContent("complete"))
            )
        )
        val collected = mutableListOf<GatewayStreamEvent>()
        val job = backgroundScope.launch { source(connector, observer = observer).events().collect { collected += it } }
        runCurrent()
        advanceTimeBy(30_000)
        assertTrue(collected.contains(GatewayStreamEvent.WaitingForNetwork))
        assertEquals("no connect while offline", 1, connector.lastEventIds.size)

        observer.flow.value = NetworkStatus.Unknown.copy(networkHandle = 2L)
        runCurrent()
        job.join()
        assertEquals(2, connector.lastEventIds.size)
        assertEquals(1, collected.filterIsInstance<GatewayStreamEvent.Reconnecting>().single().attempt)
    }

    @Test
    fun networkWaitLongerThanTheWindowExpires() = runTest {
        val observer = FakeObserver()
        val connector = ScriptedConnector(
            listOf({ sink ->
                sink.onEvent(text(1, "a"))
                observer.flow.value = NetworkStatus.Disconnected
                SseConnectionEnd.Closed
            })
        )
        var error: Throwable? = null
        backgroundScope.launch {
            error = runCatching { source(connector, observer = observer).events().toList() }.exceptionOrNull()
        }
        runCurrent()
        advanceTimeBy(StreamResumePolicy().resumeWindowMillis + 1_000)
        runCurrent()
        assertEquals(ResumeStatus.EXPIRED, (error as StreamResumeUnavailableException).status)
    }

    @Test
    fun defaultNetworkChangeReconnectsImmediately() = runTest {
        val observer = FakeObserver()
        val connector = ScriptedConnector(
            listOf(
                { sink ->
                    sink.onOpen(200, streamId, null)
                    sink.onEvent(text(1, "a"))
                    awaitCancellation()
                },
                end(SseConnectionEnd.NoContent("complete"))
            )
        )
        val collected = mutableListOf<GatewayStreamEvent>()
        val job = backgroundScope.launch { source(connector, observer = observer).events().collect { collected += it } }
        runCurrent()
        observer.flow.value = NetworkStatus.Unknown.copy(networkHandle = 99L)
        runCurrent()
        job.join()
        val reconnect = collected.filterIsInstance<GatewayStreamEvent.Reconnecting>().single()
        assertEquals(DropReason.NETWORK_CHANGED, reconnect.reason)
        assertEquals(0L, reconnect.delayMillis)
        assertEquals(listOf(null, "$streamId:1"), connector.lastEventIds)
    }

    @Test
    fun cancellingDuringTheWaitStopsReconnecting() = runTest {
        val connector = ScriptedConnector(listOf(frames(text(1, "a")), end(SseConnectionEnd.NoContent("complete"))))
        val job = backgroundScope.launch {
            source(connector, sleep = { awaitCancellation() }).events().collect { }
        }
        runCurrent()
        job.cancel()
        runCurrent()
        assertEquals(1, connector.lastEventIds.size)
    }

    @Test
    fun pluginRejectionIsNotARunTerminalAndResumesOnceToComplete() = runTest {
        val connector = ScriptedConnector(
            listOf(frames(text(1, "a"), thought(2, "plugin", "FAILED")), end(SseConnectionEnd.NoContent("complete")))
        )
        source(connector).events().toList()
        assertEquals(listOf(null, "$streamId:2"), connector.lastEventIds)
    }

    @Test
    fun eventIdParsing() {
        assertEquals(SseEventId("$streamId:42", streamId, 42), SseEventId.parse("$streamId:42"))
        assertEquals(SseEventId("opaque-7", null, null), SseEventId.parse("opaque-7"))
        assertNull(SseEventId.parse(""))
        assertNull(SseEventId.parse("bad\u0000id"))
        assertNull(SseEventId.parse(null))
    }
}
