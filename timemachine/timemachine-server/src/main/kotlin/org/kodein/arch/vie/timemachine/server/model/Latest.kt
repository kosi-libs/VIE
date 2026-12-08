package org.kodein.arch.vie.timemachine.server.model

import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence


/** The last value of something, kept with the sequence it came from: only a newer one replaces it. */
data class Latest<out T>(val sequence: TimeMachineSequence, val value: T)
