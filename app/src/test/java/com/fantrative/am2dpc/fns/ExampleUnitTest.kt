package com.fantrative.am2dpc.fns

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Example local unit test verifying package migration and core math sanity.
 */
class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun `application id matches Stage 4 package migration`() {
        assertEquals("com.fantrative.am2dpc.fns", BuildConfig.APPLICATION_ID)
    }
}
