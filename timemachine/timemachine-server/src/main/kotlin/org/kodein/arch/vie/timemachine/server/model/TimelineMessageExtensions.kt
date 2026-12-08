package org.kodein.arch.vie.timemachine.server.model

import org.kodein.arch.vie.timemachine.protocol.TimeMachineClientMessage
import org.kodein.arch.vie.timemachine.protocol.TimeMachineTimelineMessage
import kotlin.time.Instant
import kotlin.uuid.Uuid


/** The message's display time. */
val TimeMachineTimelineMessage.at: Instant
    get() = when (this) {
        is TimeMachineClientMessage.ViewModelStarted -> at
        is TimeMachineClientMessage.ViewModelClosed -> at
        is TimeMachineClientMessage.Observed -> observation.at
        is TimeMachineClientMessage.ObservationsDropped -> at
    }

/** The ViewModel the message is about. */
val TimeMachineTimelineMessage.viewModelId: Uuid
    get() = when (this) {
        is TimeMachineClientMessage.ViewModelStarted -> info.id
        is TimeMachineClientMessage.ViewModelClosed -> viewModelId
        is TimeMachineClientMessage.Observed -> observation.viewModelId
        is TimeMachineClientMessage.ObservationsDropped -> viewModelId
    }
