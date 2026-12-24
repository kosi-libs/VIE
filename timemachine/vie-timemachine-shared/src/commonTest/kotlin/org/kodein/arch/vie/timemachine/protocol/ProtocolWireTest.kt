package org.kodein.arch.vie.timemachine.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.elementDescriptors
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive


private const val VmId = "00000000-0000-0000-0000-000000000001"
private const val RequestId = "00000000-0000-0000-0000-00000000000a"
private const val At = "2024-08-30T06:40:00Z"

private const val Info =
    """{"id":"$VmId","typeName":"app.TaskListVM",""" +
        """"model":{"typeName":"app.Model","isSerializable":true,"sealedSubTypes":null},""" +
        """"intent":{"typeName":"app.Intent","isSerializable":true,"sealedSubTypes":["app.Intent.Add"]},""" +
        """"signal":{"typeName":"app.Signal","isSerializable":false,"sealedSubTypes":[]}}"""

private val vmId = Uuid.parse(VmId)
private val requestId = Uuid.parse(RequestId)
private val at = Instant.parse(At)
private val json = JsonObject(mapOf("title" to JsonPrimitive("Milk")))

private val info = VIEViewModelInfo(
    id = vmId,
    typeName = "app.TaskListVM",
    model = VIETypeInfo("app.Model", isSerializable = true),
    intent = VIETypeInfo("app.Intent", isSerializable = true, sealedSubTypes = listOf("app.Intent.Add")),
    signal = VIETypeInfo("app.Signal", isSerializable = false, sealedSubTypes = emptyList()),
)

private fun failure(reason: TimeMachineInterventionResult.Reason) =
    """{"#type":"intervention-result","requestId":"$RequestId","result":{"#type":"failure","reason":"${reason.name}","message":"why"}}""" to
        TimeMachineClientMessage.InterventionResult(requestId, TimeMachineInterventionResult.Failure(reason, "why"))

private val fromProbe: List<Pair<String, TimeMachineClientMessage>> = listOf(
    """{"#type":"hello","session":{"id":"$VmId","name":"Demo"},"protocolVersion":1}""" to
        TimeMachineClientMessage.Hello(TimeMachineSession(vmId, "Demo"), 1),
    """{"#type":"vm-started","info":$Info,"at":"$At","sequence":0}""" to
        TimeMachineClientMessage.ViewModelStarted(info, at, TimeMachineSequence(0)),
    """{"#type":"vm-info","viewModelId":"$VmId","info":$Info}""" to
        TimeMachineClientMessage.ViewModelInfo(vmId, info),
    """{"#type":"vm-info","viewModelId":"$VmId","info":null}""" to
        TimeMachineClientMessage.ViewModelInfo(vmId, null),
    """{"#type":"vm-closed","viewModelId":"$VmId","at":"$At","sequence":1}""" to
        TimeMachineClientMessage.ViewModelClosed(vmId, at, TimeMachineSequence(1)),
    """{"#type":"observed","observation":{"viewModelId":"$VmId","at":"$At","kind":"Model","typeName":"app.Model",""" +
        """"asString":"Model()","asJson":{"title":"Milk"},"interventionId":null,"delivery":null,"truncated":false},"sequence":2}""" to
        TimeMachineClientMessage.Observed(VIEObservation(vmId, at, VIEObjectKind.Model, "app.Model", "Model()", json), TimeMachineSequence(2)),
    """{"#type":"observed","observation":{"viewModelId":"$VmId","at":"$At","kind":"Intent","typeName":"app.Intent.Add",""" +
        """"asString":"Add","asJson":null,"interventionId":"$RequestId","delivery":null,"truncated":true},"sequence":3}""" to
        TimeMachineClientMessage.Observed(
            VIEObservation(vmId, at, VIEObjectKind.Intent, "app.Intent.Add", "Add", interventionId = requestId, truncated = true),
            TimeMachineSequence(3),
        ),
    """{"#type":"observed","observation":{"viewModelId":"$VmId","at":"$At","kind":"Signal","typeName":"app.Signal.Saved",""" +
        """"asString":"Saved","asJson":null,"interventionId":null,"delivery":"Event","truncated":false},"sequence":4}""" to
        TimeMachineClientMessage.Observed(
            VIEObservation(vmId, at, VIEObjectKind.Signal, "app.Signal.Saved", "Saved", delivery = VIESignalDelivery.Event),
            TimeMachineSequence(4),
        ),
    """{"#type":"observed","observation":{"viewModelId":"$VmId","at":"$At","kind":"Signal","typeName":"app.Signal.GoBack",""" +
        """"asString":"GoBack","asJson":null,"interventionId":null,"delivery":"Effect","truncated":false},"sequence":5}""" to
        TimeMachineClientMessage.Observed(
            VIEObservation(vmId, at, VIEObjectKind.Signal, "app.Signal.GoBack", "GoBack", delivery = VIESignalDelivery.Effect),
            TimeMachineSequence(5),
        ),
    """{"#type":"observations-dropped","viewModelId":"$VmId","count":3,"at":"$At","sequence":6}""" to
        TimeMachineClientMessage.ObservationsDropped(vmId, 3, at, TimeMachineSequence(6)),
    """{"#type":"intervention-result","requestId":"$RequestId","result":{"#type":"success"}}""" to
        TimeMachineClientMessage.InterventionResult(requestId, TimeMachineInterventionResult.Success),
) + TimeMachineInterventionResult.Reason.entries.map(::failure)

private val fromInspector: List<Pair<String, TimeMachineServerMessage>> = listOf(
    """{"#type":"welcome"}""" to TimeMachineServerMessage.Welcome,
    """{"#type":"rejected","protocolVersion":1}""" to TimeMachineServerMessage.Rejected(1),
    """{"#type":"received","sequence":6}""" to TimeMachineServerMessage.Received(TimeMachineSequence(6)),
    """{"#type":"request-vm-info","viewModelId":"$VmId"}""" to TimeMachineServerMessage.RequestViewModelInfo(vmId),
) + VIEObjectKind.entries.map { kind ->
    """{"#type":"intervene","requestId":"$RequestId","viewModelId":"$VmId","kind":"${kind.name}","typeName":"app.T","asJson":{"title":"Milk"}}""" to
        TimeMachineServerMessage.Intervene(requestId, vmId, kind, "app.T", json)
}

/** The `#type` of every message [this] sealed serializer's descriptor knows. */
@OptIn(ExperimentalSerializationApi::class)
private fun SerialDescriptor.messageNames(): Set<String> = getElementDescriptor(1).elementNames.toSet()

private fun JsonElement.messageName(): String = jsonObject.getValue("#type").jsonPrimitive.content

/** The fields of [this], and of what it holds, that a peer may send as `null`, as `type.field`. */
@OptIn(ExperimentalSerializationApi::class)
private fun SerialDescriptor.nullableFields(): Set<String> {
    val name = serialName.removeSuffix("?")
    if (name.startsWith("kotlinx.serialization.json")) return emptySet()
    return when (kind) {
        PolymorphicKind.SEALED -> getElementDescriptor(1).elementDescriptors.flatMap { it.nullableFields() }
        StructureKind.CLASS -> (0 until elementsCount).flatMap { index ->
            val field = getElementDescriptor(index)
            val own = if (field.isNullable) listOf("${name.substringAfterLast('.')}.${getElementName(index)}") else emptyList()
            own + field.nullableFields()
        }
        StructureKind.LIST -> getElementDescriptor(0).nullableFields()
        else -> emptyList()
    }.toSet()
}

/** Whether [this] holds everything [frozen] does: a field added since is no difference. */
private fun JsonElement.holds(frozen: JsonElement): Boolean = when (frozen) {
    is JsonObject -> this is JsonObject && frozen.all { (key, value) -> this[key]?.holds(value) == true }
    is JsonArray -> this is JsonArray && size == frozen.size && zip(frozen).all { (mine, value) -> mine.holds(value) }
    else -> this == frozen
}

private fun assertHolds(frozen: String, written: String) =
    assertTrue(Json.parseToJsonElement(written).holds(Json.parseToJsonElement(frozen)), "Written as\n$written\nwhich does not hold\n$frozen")


/**
 * The wire, written out: each message as VIE 0.3.0 writes it, which is what this protocol version has to
 * go on reading and writing. A change that fails one of these tests is one a peer may not survive: see the
 * compatibility rules of the protocol's page.
 *
 * A literal is not edited while the protocol version stays: a field added with a default is read from
 * these as its default, and written beside what they hold.
 */
class ProtocolWireTest {

    @Test
    fun whatAProbeSendsIsWrittenAsFrozen() = fromProbe.forEach { (literal, message) ->
        assertHolds(literal, TimeMachineJson.encodeToString(TimeMachineClientMessage.serializer(), message))
    }

    @Test
    fun whatAProbeSendsIsReadFromItsFrozenForm() = fromProbe.forEach { (literal, message) ->
        assertEquals(message, TimeMachineJson.decodeFromString(TimeMachineClientMessage.serializer(), literal))
    }

    @Test
    fun whatAnInspectorSendsIsWrittenAsFrozen() = fromInspector.forEach { (literal, message) ->
        assertHolds(literal, TimeMachineJson.encodeToString(TimeMachineServerMessage.serializer(), message))
    }

    @Test
    fun whatAnInspectorSendsIsReadFromItsFrozenForm() = fromInspector.forEach { (literal, message) ->
        assertEquals(message, TimeMachineJson.decodeFromString(TimeMachineServerMessage.serializer(), literal))
    }

    /** A message or a constant added to the protocol fails here until its frozen form is written. */
    @Test
    fun everyMessageAndConstantHasItsFrozenForm() {
        val sent = fromProbe.map { Json.parseToJsonElement(it.first) }
        assertEquals(TimeMachineClientMessage.serializer().descriptor.messageNames(), sent.map { it.messageName() }.toSet())
        assertEquals(TimeMachineServerMessage.serializer().descriptor.messageNames(), fromInspector.map { Json.parseToJsonElement(it.first).messageName() }.toSet())
        assertEquals(
            TimeMachineInterventionResult.serializer().descriptor.messageNames(),
            sent.mapNotNull { it.jsonObject["result"]?.messageName() }.toSet(),
        )
        assertEquals(
            listOf("UnknownViewModel", "ClosedViewModel", "NotSerializable", "UnknownType", "BadJson", "ProbeFailure"),
            TimeMachineInterventionResult.Reason.entries.map { it.name },
        )
        assertEquals(listOf("Model", "Intent", "Signal"), VIEObjectKind.entries.map { it.name })
        assertEquals(listOf("Event", "Effect"), VIESignalDelivery.entries.map { it.name })
    }

    /** A field made nullable writes the literals as before, and then a `null` the other side cannot read. */
    @Test
    fun onlyTheseFieldsMayBeNull() = assertEquals(
        setOf(
            "vm-info.info",
            "VIETypeInfo.sealedSubTypes",
            "VIEObservation.asJson",
            "VIEObservation.interventionId",
            "VIEObservation.delivery",
            "failure.message",
        ),
        TimeMachineClientMessage.serializer().descriptor.nullableFields() + TimeMachineServerMessage.serializer().descriptor.nullableFields(),
    )
}
