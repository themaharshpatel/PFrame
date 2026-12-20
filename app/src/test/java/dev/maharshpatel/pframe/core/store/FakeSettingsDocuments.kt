package dev.maharshpatel.pframe.core.store

import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Settings
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * [SettingsDocuments] for tests: each document URI is an in-memory byte array, written and
 * read through [repository]'s stream export and import.
 *
 * @param usePicker as on Android 11+ when true.
 */
class FakeSettingsDocuments(
    private val repository: SettingsRepository,
    override val usePicker: Boolean = false,
) : SettingsDocuments {

    /** Documents by URI. */
    val files = mutableMapOf<String, ByteArray>()

    override suspend fun exportTo(uri: String, includeSecrets: Boolean): Outcome<Unit> {
        val out = ByteArrayOutputStream()
        return repository.exportTo(out, includeSecrets).also { files[uri] = out.toByteArray() }
    }

    override suspend fun importFrom(uri: String): Outcome<Settings> {
        val bytes = files[uri] ?: return Outcome.Err(dev.maharshpatel.pframe.core.model.Failure.NotFound)
        return repository.importFrom(ByteArrayInputStream(bytes))
    }
}
