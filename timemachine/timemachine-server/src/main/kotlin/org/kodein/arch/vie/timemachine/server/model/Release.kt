package org.kodein.arch.vie.timemachine.server.model


/**
 * A release whose inspector is newer than the one running.
 *
 * @property vie The release's VIE version.
 * @property notes The page of the release.
 */
data class Release(val vie: String, val notes: String)
