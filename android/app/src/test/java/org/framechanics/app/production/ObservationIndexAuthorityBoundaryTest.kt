package org.framechanics.app.production

import org.framechanics.app.gate2.contract.ObservationIndex
import org.framechanics.app.result.SubmitSafeScientificExecutor
import org.framechanics.app.result.SubmitScientificExecutionRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the public production Submit surface, not test-only construction of the Gate 2 DTO. */
class ObservationIndexAuthorityBoundaryTest {
    @Test fun `production submit surface cannot accept caller supplied observation index`() {
        assertTrue(SubmitScientificExecutionRequest::class.java.declaredFields.none { it.type == ObservationIndex::class.java })
        assertTrue(SubmitSafeScientificExecutor::class.java.methods.none { method -> method.parameterTypes.any { it == ObservationIndex::class.java } })
        assertTrue(SubmitSafeScientificExecutor::class.java.declaredFields.none { it.type == ObservationIndex::class.java })
    }

    @Test fun `production pipeline obtains its index only from the admitted submit request`() {
        val execute = ProductionRawPipeline::class.java.declaredMethods.single { it.name == "execute" }
        assertEquals(listOf(SubmitScientificExecutionRequest::class.java), execute.parameterTypes.toList())
        assertTrue(ProductionCameraMeasurementAdapter::class.java.declaredMethods
            .single { it.name == "execute" }.parameterTypes.contains(ObservationIndex::class.java))
    }
}
