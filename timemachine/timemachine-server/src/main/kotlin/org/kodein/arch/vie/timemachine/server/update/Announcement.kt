package org.kodein.arch.vie.timemachine.server.update

import org.kodein.arch.vie.timemachine.server.core.TimeMachineEvent
import org.kodein.arch.vie.timemachine.server.store.TimeMachineStore


/**
 * Tells [store] of a newer inspector, if there is one. Only an installed application has a [version] to
 * compare: run from the sources, the inspector asks nothing of anyone.
 */
internal suspend fun announceNewerRelease(
    store: TimeMachineStore,
    version: String? = System.getProperty(VersionProperty),
    manifest: String = System.getProperty(ManifestProperty) ?: LatestManifest,
) {
    if (version == null) return
    newerRelease(version, manifest)?.let { store.post(TimeMachineEvent.ReleaseFound(it)) }
}
