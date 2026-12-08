package org.kodein.arch.vie.timemachine.server.store

/** The outcome of an event: the next state, and the commands to execute, in order. */
data class Transition(val state: TimeMachineState, val commands: List<Command> = emptyList())
