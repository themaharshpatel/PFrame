package dev.maharshpatel.pframe.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * `LocalDate` as an ISO date string (`2026-12-19`). Used by [Settings] and [PoolQuery] so that
 * F01 storage and F03's query hash have one stable text form.
 */
object LocalDateSerializer : KSerializer<LocalDate> {
    /** String descriptor. */
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("pframe.LocalDate", PrimitiveKind.STRING)

    /** Writes `yyyy-MM-dd`. */
    override fun serialize(encoder: Encoder, value: LocalDate) =
        encoder.encodeString(value.toString())

    /** Reads `yyyy-MM-dd`. */
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

/** `LocalTime` as `HH:mm` (F01 storage rule). Seconds are dropped. */
object LocalTimeSerializer : KSerializer<LocalTime> {
    private val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /** String descriptor. */
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("pframe.LocalTime", PrimitiveKind.STRING)

    /** Writes `HH:mm`. */
    override fun serialize(encoder: Encoder, value: LocalTime) =
        encoder.encodeString(value.format(FORMAT))

    /** Reads `HH:mm` (also accepts `HH:mm:ss`). */
    override fun deserialize(decoder: Decoder): LocalTime = LocalTime.parse(decoder.decodeString())
}

/** `LocalDateTime` as an ISO string (`2026-12-19T08:30:00`). */
object LocalDateTimeSerializer : KSerializer<LocalDateTime> {
    /** String descriptor. */
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("pframe.LocalDateTime", PrimitiveKind.STRING)

    /** Writes ISO local date-time. */
    override fun serialize(encoder: Encoder, value: LocalDateTime) =
        encoder.encodeString(value.toString())

    /** Reads ISO local date-time. */
    override fun deserialize(decoder: Decoder): LocalDateTime =
        LocalDateTime.parse(decoder.decodeString())
}

/** `Instant` as an ISO-8601 UTC string (`2026-12-19T08:30:00Z`). */
object InstantSerializer : KSerializer<Instant> {
    /** String descriptor. */
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("pframe.Instant", PrimitiveKind.STRING)

    /** Writes ISO instant. */
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())

    /** Reads ISO instant. */
    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
}
