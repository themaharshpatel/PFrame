package dev.maharshpatel.pframe.images

import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.net.ErrorMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ImageKeysTest {

    private val preview = "https://immich.test/api/assets/a1/thumbnail?size=preview"

    @Test
    fun `disk key is the url without query plus size`() {
        assertEquals("https://immich.test/api/assets/a1/thumbnail#size=preview", ImageKeys.diskKey(preview))
        assertEquals(ImageKeys.diskKey(preview), ImageKeys.diskKey(preview))
        assertEquals(
            ImageKeys.diskKey(preview),
            ImageKeys.diskKey("https://immich.test/api/assets/a1/thumbnail?c=xyz&size=preview"),
        )
    }

    @Test
    fun `disk key differs by id and by size`() {
        assertNotEquals(ImageKeys.diskKey(preview), ImageKeys.diskKey(preview.replace("a1", "a2")))
        assertNotEquals(ImageKeys.diskKey(preview), ImageKeys.diskKey(preview.replace("preview", "thumbnail")))
    }

    @Test
    fun `url without size keeps its path only`() {
        assertEquals(
            "https://immich.test/api/people/p1/thumbnail",
            ImageKeys.diskKey("https://immich.test/api/people/p1/thumbnail?x=1"),
        )
    }

    @Test
    fun `http failures of an image request`() {
        assertEquals(Failure.NotFound, ImageFailures.fromHttp(404, "application/json", preview))
        assertEquals(Failure.NotFound, ImageFailures.fromHttp(404, null, preview))
        assertEquals(Failure.Server(502), ImageFailures.fromHttp(502, null, preview))
        assertEquals(Failure.InvalidApiKey, ImageFailures.fromHttp(401, "application/json", preview))
        assertEquals(
            Failure.RejectedBeforeImmich(401, ErrorMapping.HINT_GATE),
            ImageFailures.fromHttp(401, "text/html", preview),
        )
        assertEquals(
            Failure.MissingPermission("/assets/a1/thumbnail", null),
            ImageFailures.fromHttp(403, "application/json", preview),
        )
    }
}
