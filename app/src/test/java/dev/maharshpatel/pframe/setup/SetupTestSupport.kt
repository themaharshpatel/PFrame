package dev.maharshpatel.pframe.setup

import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeImmichRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.ServerInfo
import dev.maharshpatel.pframe.core.contracts.fakes.SampleData

/** In-memory [SetupDraftStore]. */
class InMemorySetupDraftStore(var draft: SetupDraft? = null) : SetupDraftStore {
    /** Number of [clear] calls. */
    var clears = 0

    override suspend fun read(): SetupDraft? = draft

    override suspend fun write(draft: SetupDraft) {
        this.draft = draft
    }

    override suspend fun clear() {
        clears++
        draft = null
    }
}

/**
 * Arguments of one `testConnection` call.
 */
data class TestCall(val url: String, val headers: List<HeaderPair>, val apiKey: String)

/** [ImmichRepository] whose `testConnection` records its arguments and answers [answer]. */
class RecordingImmich(
    private val delegate: FakeImmichRepository = FakeImmichRepository(),
) : ImmichRepository by delegate {

    /** Calls made, in order. */
    val calls = mutableListOf<TestCall>()

    /** What the next `testConnection` returns. */
    var answer: Outcome<ServerInfo> = Outcome.Ok(SampleData.serverInfo)

    /** Fails the next test with [failure]. */
    fun failWith(failure: Failure) {
        answer = Outcome.Err(failure)
    }

    override suspend fun testConnection(url: String, headers: List<HeaderPair>, apiKey: String): Outcome<ServerInfo> {
        calls += TestCall(url, headers, apiKey)
        return answer
    }
}
