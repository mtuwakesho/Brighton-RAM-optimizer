package com.brighton.ramoptimizer

import com.brighton.ramoptimizer.domain.percentUsed
import org.junit.Assert.assertEquals
import org.junit.Test

class AdviceTest {
    @Test
    fun percentIsCorrect() {
        assertEquals(75, percentUsed(4000, 1000))
        assertEquals(0, percentUsed(0, 0))
    }
}
