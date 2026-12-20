package dev.maharshpatel.pframe.setup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.SemVer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** F08 section 3: the exact English text of each `Failure` (CON-6). */
@RunWith(RobolectricTestRunner::class)
class SetupTextsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(failure: Failure): String {
        val t = SetupRules.failureText(failure)
        return context.getString(t.id, *t.args.toTypedArray())
    }

    @Test
    fun specTexts() {
        assertEquals("Can't reach the server. Check the URL and that the frame is online.", text(Failure.Unreachable()))
        assertEquals("Secure connection failed (TLS). Check the server's certificate.", text(Failure.Tls()))
        assertEquals("The server took too long to answer.", text(Failure.Timeout))
        assertEquals(
            "Rejected before reaching Immich. A proxy or access gate refused the request; check the custom headers.",
            text(Failure.RejectedBeforeImmich(403, "html")),
        )
        assertEquals("Immich rejected the API key.", text(Failure.InvalidApiKey))
        assertEquals("The API key lacks a needed permission: user.read.", text(Failure.MissingPermission("/users/me", "user.read")))
        assertEquals("Immich 1.99.0 is too old. PFrame needs 3.4.0 or newer.", text(Failure.ServerTooOld(SemVer(1, 99, 0), SemVer.MIN_IMMICH)))
        assertEquals("Unexpected answer from the server (HTTP 500).", text(Failure.Server(500)))
        assertEquals("Unexpected answer from the server (not an Immich server).", text(Failure.BadResponse("not an Immich server")))
    }
}
