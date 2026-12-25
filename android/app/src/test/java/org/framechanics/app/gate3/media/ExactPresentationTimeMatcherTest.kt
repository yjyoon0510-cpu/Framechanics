package org.framechanics.app.gate3.media

import org.framechanics.app.gate3.contract.DecodedSampleIdentityStatus
import org.framechanics.app.gate3.ingest.Gate2VideoSampleRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExactPresentationTimeMatcherTest {
    @Test
    fun `unique decoder PTS maps to the stable Gate 2 sample identity`() {
        val matcher = ExactPresentationTimeMatcher(
            listOf(Gate2VideoSampleRef("sample_7", 123_456L, 7L)),
        )

        val result = matcher.match(123_456L)

        assertEquals(DecodedSampleIdentityStatus.EXACT_PTS_UNIQUE, result.status)
        assertEquals(listOf("sample_7"), result.gate2SampleIds)
    }

    @Test
    fun `duplicate PTS retains all sample identities and is not forced unique`() {
        val matcher = ExactPresentationTimeMatcher(
            listOf(
                Gate2VideoSampleRef("sample_b", 5_000L, 2L),
                Gate2VideoSampleRef("sample_a", 5_000L, 1L),
            ),
        )

        val result = matcher.match(5_000L)

        assertEquals(DecodedSampleIdentityStatus.AMBIGUOUS_DUPLICATE_PTS, result.status)
        assertEquals(listOf("sample_a", "sample_b"), result.gate2SampleIds)
    }

    @Test
    fun `unmatched decoder PTS remains explicitly unmatched`() {
        val result = ExactPresentationTimeMatcher(emptyList()).match(9_000L)

        assertEquals(DecodedSampleIdentityStatus.UNMATCHED_DECODER_PTS, result.status)
        assertTrue(result.gate2SampleIds.isEmpty())
    }
}
