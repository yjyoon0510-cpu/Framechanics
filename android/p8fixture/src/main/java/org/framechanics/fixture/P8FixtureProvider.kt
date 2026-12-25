package org.framechanics.fixture

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * A separately installed, test-only source of immutable fixture bytes. It deliberately has no
 * dependency on Framechanics production code or storage.
 */
class P8FixtureProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "video/mp4"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        require(mode == "r") { "Fixtures are read-only" }
        require(uri.authority == AUTHORITY) { "Unexpected fixture authority" }
        val name = requireNotNull(uri.lastPathSegment)
        require(name in FIXTURES) { "Unknown P8 fixture" }
        val appContext = requireNotNull(context)
        val local = File(appContext.cacheDir, name)
        if (!local.isFile) {
            appContext.assets.open(name).use { input ->
                local.outputStream().buffered().use(input::copyTo)
            }
        }
        return ParcelFileDescriptor.open(local, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        const val AUTHORITY = "org.framechanics.fixture.p8fixtures"
        val FIXTURES = setOf(
            "av_e2e_1_clear_sync.mp4",
            "av_e2e_2_distractor.mp4",
            "av_e2e_3_unresolved_source.mp4",
            "av_e2e_4_visual_only.mp4",
            "av_e2e_5_ambiguous_pairs.mp4",
            "av_e2e_6_variable_pts.mp4",
            "p12_mass_ratio_2_to_1.mp4",
            "p12_mass_ratio_1_to_1.mp4",
            "p12_mass_ratio_1_to_1_v2.mp4",
            "p12_mass_ratio_3_to_1.mp4",
            "p12_three_body_ambiguous.mp4",
            "p22_wall_impact_rebound.mp4",
            "p22_wall_impact_two_body_ambiguous.mp4",
        )
    }
}
