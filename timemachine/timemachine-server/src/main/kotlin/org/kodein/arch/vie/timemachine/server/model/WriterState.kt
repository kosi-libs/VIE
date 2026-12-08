package org.kodein.arch.vie.timemachine.server.model

/** Whether the store's writer still applies events: see `TimeMachineStore`. */
sealed interface WriterState {
    data object Running : WriterState

    /** Its scope was cancelled: no event is applied any more; `TimeMachineStore.post` drops them. */
    data object Stopped : WriterState

    /**
     * A failure it does not catch stopped it, as [Stopped]: the state stays the last one, no probe is
     * acknowledged, no intervention sent.
     *
     * @property message What the failure says of itself.
     */
    data class Failed(val message: String) : WriterState
}
