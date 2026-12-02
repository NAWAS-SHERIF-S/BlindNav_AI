package com.blindnavai.app.utilities

import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionEvaluatorTest {

    @Test
    fun evaluate_handlesAllRuntimePermissionStatesAccurately() {
        assertEquals(
            PermissionStatus.NOT_REQUESTED,
            PermissionEvaluator.evaluate(
                isGranted = false,
                hasRequestedBefore = false,
                shouldShowRationale = false
            )
        )

        assertEquals(
            PermissionStatus.RATIONALE_REQUIRED,
            PermissionEvaluator.evaluate(
                isGranted = false,
                hasRequestedBefore = true,
                shouldShowRationale = true
            )
        )

        assertEquals(
            PermissionStatus.PERMANENTLY_DENIED,
            PermissionEvaluator.evaluate(
                isGranted = false,
                hasRequestedBefore = true,
                shouldShowRationale = false
            )
        )

        assertEquals(
            PermissionStatus.GRANTED,
            PermissionEvaluator.evaluate(
                isGranted = true,
                hasRequestedBefore = true,
                shouldShowRationale = false
            )
        )
    }
}
