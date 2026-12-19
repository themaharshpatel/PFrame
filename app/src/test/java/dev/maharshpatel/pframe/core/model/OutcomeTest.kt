package dev.maharshpatel.pframe.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class OutcomeTest {

    private val ok: Outcome<Int> = Outcome.Ok(2)
    private val err: Outcome<Int> = Outcome.Err(Failure.Timeout)

    @Test
    fun mapTransformsOkAndKeepsErr() {
        assertEquals(Outcome.Ok("4"), ok.map { (it * 2).toString() })
        assertEquals(Outcome.Err(Failure.Timeout), err.map { it * 2 })
    }

    @Test
    fun onOkRunsOnlyForOk() {
        var seen: Int? = null
        assertSame(ok, ok.onOk { seen = it })
        assertEquals(2, seen)
        seen = null
        assertSame(err, err.onOk { seen = it })
        assertNull(seen)
    }

    @Test
    fun onErrRunsOnlyForErr() {
        var seen: Failure? = null
        assertSame(err, err.onErr { seen = it })
        assertEquals(Failure.Timeout, seen)
        seen = null
        ok.onErr { seen = it }
        assertNull(seen)
    }

    @Test
    fun getOrNullAndFailureOrNull() {
        assertEquals(2, ok.getOrNull())
        assertNull(err.getOrNull())
        assertNull(ok.failureOrNull())
        assertEquals(Failure.Timeout, err.failureOrNull())
    }

    @Test
    fun connectivityFailures() {
        assertEquals(true, Failure.Unreachable().isConnectivityProblem)
        assertEquals(true, Failure.Timeout.isConnectivityProblem)
        assertEquals(true, Failure.Server(503).isConnectivityProblem)
        assertEquals(false, Failure.InvalidApiKey.isConnectivityProblem)
        assertEquals(false, Failure.NotFound.isConnectivityProblem)
    }
}
