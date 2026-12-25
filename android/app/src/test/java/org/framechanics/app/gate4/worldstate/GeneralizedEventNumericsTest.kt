package org.framechanics.app.gate4.worldstate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralizedEventNumericsTest {
    @Test fun `singular and semidefinite change covariance refuses precision`() {
        assertNull(GeneralizedEventNumerics.squaredMahalanobis(listOf(1.0, 1.0), listOf(listOf(1.0, 1.0), listOf(1.0, 1.0))))
        assertNull(GeneralizedEventNumerics.squaredMahalanobis(listOf(1.0, 0.0), listOf(listOf(0.0, 0.0), listOf(0.0, 1.0))))
    }

    @Test fun `highly correlated positive covariance remains finite without diagonalization`() {
        val value = GeneralizedEventNumerics.squaredMahalanobis(listOf(0.01, -0.01), listOf(listOf(1.0, 0.999), listOf(0.999, 1.0)))
        assertTrue(value != null && value.isFinite() && value > 0.0)
    }

    @Test fun `zero change has zero normalized magnitude when covariance is valid`() {
        assertEquals(0.0, GeneralizedEventNumerics.squaredMahalanobis(listOf(0.0, 0.0), listOf(listOf(2.0, 0.5), listOf(0.5, 1.0)))!!, 0.0)
    }
}
