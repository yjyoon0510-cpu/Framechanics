package org.framechanics.app.p6

import android.net.Uri

/** Test-only fixture URI contract. The manifest declaration is verified against this value. */
object P8FixtureTransport {
    const val AUTHORITY = "org.framechanics.fixture.p8fixtures"
    const val PACKAGE_NAME = "org.framechanics.fixture"
    const val PROVIDER_CLASS = "org.framechanics.fixture.P8FixtureProvider"
    const val CLEAR_SYNC_FIXTURE = "av_e2e_1_clear_sync.mp4"

    fun uriFor(name: String): Uri = Uri.Builder()
        .scheme("content")
        .authority(AUTHORITY)
        .appendPath(name)
        .build()
}
