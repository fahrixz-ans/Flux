package com.fantrative.keytravia

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Local unit test verifying KeyTravia package migration and core sanity.
 */
class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun `application id matches KeyTravia Stage 5 package migration`() {
        assertEquals("com.fantrative.keytravia", BuildConfig.APPLICATION_ID)
    }
}
