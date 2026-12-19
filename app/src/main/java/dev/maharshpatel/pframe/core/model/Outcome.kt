package dev.maharshpatel.pframe.core.model

/**
 * Result of any operation that can fail. Repositories never throw to callers; they return an
 * [Outcome] instead (F00 section 5).
 *
 * @param T type of the value on success.
 */
sealed interface Outcome<out T> {

    /** Success, carrying [value]. */
    data class Ok<out T>(val value: T) : Outcome<T>

    /** Failure, carrying the typed [failure] reason. */
    data class Err(val failure: Failure) : Outcome<Nothing>
}

/** Transforms the value of an [Outcome.Ok]; an [Outcome.Err] passes through unchanged. */
inline fun <T, R> Outcome<T>.map(transform: (T) -> R): Outcome<R> = when (this) {
    is Outcome.Ok -> Outcome.Ok(transform(value))
    is Outcome.Err -> this
}

/** Runs [action] with the value when this is [Outcome.Ok]; returns this outcome unchanged. */
inline fun <T> Outcome<T>.onOk(action: (T) -> Unit): Outcome<T> {
    if (this is Outcome.Ok) action(value)
    return this
}

/** Runs [action] with the failure when this is [Outcome.Err]; returns this outcome unchanged. */
inline fun <T> Outcome<T>.onErr(action: (Failure) -> Unit): Outcome<T> {
    if (this is Outcome.Err) action(failure)
    return this
}

/** The value of an [Outcome.Ok], or null for an [Outcome.Err]. */
fun <T> Outcome<T>.getOrNull(): T? = when (this) {
    is Outcome.Ok -> value
    is Outcome.Err -> null
}

/** The failure of an [Outcome.Err], or null for an [Outcome.Ok]. */
fun <T> Outcome<T>.failureOrNull(): Failure? = when (this) {
    is Outcome.Ok -> null
    is Outcome.Err -> failure
}
