package org.kodein.arch.vie.timemachine.server.store

/** The default of [Limits.maxChars]: 32 Mi characters. */
const val DefaultMaxChars: Long = 32L * 1024 * 1024

/**
 * How much timeline each ViewModel keeps: [maxRows] rows or [maxChars] characters of frame
 * text, whichever comes first. A row weighs its frame's length in characters.
 */
data class Limits(val maxRows: Int = 1_000, val maxChars: Long = DefaultMaxChars)
