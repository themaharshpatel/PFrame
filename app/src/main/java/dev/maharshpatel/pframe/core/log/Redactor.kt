package dev.maharshpatel.pframe.core.log

/**
 * Replaces every known secret in log text with `***` (CON-7, F00 section 7).
 *
 * F01 calls [setSecrets] with the API key and every header value after each settings change.
 * Thread-safe: the secret list is replaced atomically.
 */
class Redactor {

    @Volatile
    private var secrets: List<String> = emptyList()

    /**
     * Sets the secrets to hide. Blank values are ignored. Longer secrets are replaced first so
     * a secret that contains another is hidden whole.
     */
    fun setSecrets(values: Collection<String>) {
        secrets = values.filter { it.isNotBlank() }.distinct().sortedByDescending { it.length }
    }

    /** [text] with every secret replaced by [MASK]. */
    fun redact(text: String): String {
        var out = text
        for (secret in secrets) {
            if (out.contains(secret)) out = out.replace(secret, MASK)
        }
        return out
    }

    /** Companion with the mask text. */
    companion object {
        /** Replacement text for a secret. */
        const val MASK = "***"
    }
}

/** Helpers to keep URLs out of logs (F00 section 7: path only, never a query string). */
object LogUrls {

    /**
     * The path of [url] without scheme, host, port, query or fragment, for example
     * `https://h/api/assets/1/thumbnail?size=preview` gives `/api/assets/1/thumbnail`.
     * Text that is not an absolute URL is returned without its query and fragment.
     */
    fun pathOnly(url: String): String {
        val noQuery = url.substringBefore('#').substringBefore('?')
        val schemeEnd = noQuery.indexOf("://")
        if (schemeEnd < 0) return noQuery
        val pathStart = noQuery.indexOf('/', schemeEnd + 3)
        return if (pathStart < 0) "/" else noQuery.substring(pathStart)
    }
}
