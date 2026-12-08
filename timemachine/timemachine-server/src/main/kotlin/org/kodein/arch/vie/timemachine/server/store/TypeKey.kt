package org.kodein.arch.vie.timemachine.server.store

import org.kodein.arch.vie.timemachine.protocol.VIEObjectKind


/** An observed object's type, as the latest JSON per type is indexed. */
data class TypeKey(val kind: VIEObjectKind, val typeName: String)
