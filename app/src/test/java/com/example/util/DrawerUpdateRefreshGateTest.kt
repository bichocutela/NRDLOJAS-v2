package com.example.util

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerUpdateRefreshGateTest {
    @Test
    fun firstOpenChecksAndReopeningUsesRecentSuccess() = runBlocking {
        var now = 100_000L
        var lastSuccess = 0L
        var checks = 0
        val gate = DrawerUpdateRefreshGate { now }
        suspend fun open() = gate.runIfDue({ lastSuccess }) {
            checks++; lastSuccess = now
        }
        open()
        now += 30_000L
        open()
        assertEquals(1, checks)
        now += 60_000L
        open()
        assertEquals(2, checks)
    }

    @Test
    fun recentWorkerResultAvoidsDuplicateRequestOnFirstOpen() = runBlocking {
        var now = 100_000L
        val gate = DrawerUpdateRefreshGate { now }
        var checks = 0
        gate.runIfDue({ 99_000L }) { checks++ }
        assertEquals(0, checks)
        now += 90_000L
        gate.runIfDue({ 99_000L }) { checks++ }
        assertEquals(1, checks)
    }

    @Test
    fun offlineFailureCanRetryWithoutHammeringGithub() = runBlocking {
        var now = 100_000L
        var checks = 0
        val gate = DrawerUpdateRefreshGate { now }
        repeat(5) { gate.runIfDue({ 0L }) { checks++ } }
        assertEquals(1, checks)
        now += 30_000L
        gate.runIfDue({ 0L }) { checks++ }
        assertEquals(2, checks)
    }

    @Test
    fun simultaneousMasterAndDrawerChecksShareOneRequest() = runBlocking {
        val gate = DrawerUpdateRefreshGate { 100_000L }
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var checks = 0
        val first = launch {
            gate.runIfDue({ 0L }) {
                checks++
                started.complete(Unit)
                finish.await()
            }
        }
        started.await()
        val second = launch { gate.runIfDue({ 0L }) { checks++ } }
        finish.complete(Unit)
        first.join()
        second.join()
        assertEquals(1, checks)
    }
}
