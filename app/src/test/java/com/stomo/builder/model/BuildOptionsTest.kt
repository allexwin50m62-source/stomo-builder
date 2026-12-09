package com.stomo.builder.model

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildOptionsTest {
    @Test
    fun rebuildsAllFourImagesWithoutPerImageSelection() {
        val defaults = BuildOptions()
        assertTrue(defaults.shouldRebuildImage("product_a"))
        assertTrue(defaults.shouldRebuildImage("system_a"))
        assertTrue(defaults.shouldRebuildImage("system_ext_a"))
        assertTrue(defaults.shouldRebuildImage("vendor_a"))

        assertTrue(defaults.shouldRebuildImage("product"))
        assertTrue(defaults.shouldRebuildImage("system"))
        assertTrue(defaults.shouldRebuildImage("system_ext"))
        assertTrue(defaults.shouldRebuildImage("vendor"))
    }

    @Test
    fun erofsCompressionLevelMustBeWithinSupportedRange() {
        assertThrows(IllegalArgumentException::class.java) {
            BuildOptions(erofsLevel = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            BuildOptions(erofsLevel = 10)
        }
    }

    @Test
    fun rejectsUnknownImagePartitions() {
        assertThrows(IllegalArgumentException::class.java) {
            BuildOptions().shouldRebuildImage("boot")
        }
    }
}
