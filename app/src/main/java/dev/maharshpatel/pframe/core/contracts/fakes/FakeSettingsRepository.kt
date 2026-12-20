package dev.maharshpatel.pframe.core.contracts.fakes

import dev.maharshpatel.pframe.core.contracts.SecretStore
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * In-memory [SettingsRepository]. Export writes plain JSON; import reads it back without
 * applying it. Does not validate.
 *
 * @param initial starting settings.
 */
class FakeSettingsRepository(initial: Settings = Settings()) : SettingsRepository {

    private val state = MutableStateFlow(initial)

    /** Number of [update] calls, for tests. */
    var updateCount: Int = 0
        private set

    /** Current settings. */
    override val settings: StateFlow<Settings> = state.asStateFlow()

    /** Returns at once: the fake is always loaded. */
    override suspend fun firstLoaded(): Settings = state.value

    /** Applies [transform] in memory. */
    override suspend fun update(transform: (Settings) -> Settings) {
        updateCount++
        state.value = transform(state.value)
    }

    /** Writes JSON; secrets are blanked unless [includeSecrets]. */
    override suspend fun exportTo(file: File, includeSecrets: Boolean): Outcome<Unit> {
        val s = state.value
        val out = if (includeSecrets) s else s.copy(
            server = s.server.copy(apiKey = "", headers = s.server.headers.map { it.copy(value = "") }),
        )
        file.writeText(JSON.encodeToString(Settings.serializer(), out))
        return Outcome.Ok(Unit)
    }

    /** Reads JSON written by [exportTo]; `server.isConfigured` is false in the result. */
    override suspend fun importFrom(file: File): Outcome<Settings> {
        val parsed = JSON.decodeFromString(Settings.serializer(), file.readText())
        return Outcome.Ok(parsed.copy(server = parsed.server.copy(isConfigured = false)))
    }

    /** Writes the same JSON as [exportTo] with a file to [out]. */
    override suspend fun exportTo(out: OutputStream, includeSecrets: Boolean): Outcome<Unit> {
        val s = state.value
        val data = if (includeSecrets) s else s.copy(
            server = s.server.copy(apiKey = "", headers = s.server.headers.map { it.copy(value = "") }),
        )
        out.write(JSON.encodeToString(Settings.serializer(), data).toByteArray())
        out.flush()
        return Outcome.Ok(Unit)
    }

    /** Reads JSON written by [exportTo] from [input]; `server.isConfigured` is false in the result. */
    override suspend fun importFrom(input: InputStream): Outcome<Settings> {
        val parsed = JSON.decodeFromString(Settings.serializer(), input.readBytes().decodeToString())
        return Outcome.Ok(parsed.copy(server = parsed.server.copy(isConfigured = false)))
    }

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}

/** [SecretStore] that "encrypts" by reversing the bytes. For tests and previews only. */
class FakeSecretStore : SecretStore {
    /** Returns [plain] reversed. */
    override fun encrypt(plain: ByteArray): ByteArray = plain.reversedArray()

    /** Returns [blob] reversed. */
    override fun decrypt(blob: ByteArray): Outcome<ByteArray> = Outcome.Ok(blob.reversedArray())
}
