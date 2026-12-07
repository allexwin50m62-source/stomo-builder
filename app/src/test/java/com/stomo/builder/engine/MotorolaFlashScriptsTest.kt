package com.stomo.builder.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class MotorolaFlashScriptsTest {
    @Test
    fun batchScriptContainsCommandsWithoutInjectedErrorChecks() {
        val plan = MotorolaFlashPlan(
            listOf(MotorolaFlashStep("flash", "boot", "boot.img", null))
        )
        val commands = MotorolaFlashScripts.renderBatch(
            plan,
            mapOf(
                "product" to 4_096_000_000L,
                "system" to 819_200_000L,
                "system_ext" to 704_000_000L,
                "vendor" to 602_112_000L
            )
        ) {}

        assertEquals(
            listOf(
                "@echo off",
                "fastboot flash boot boot.img",
                "fastboot reboot fastboot",
                "fastboot delete-logical-partition product_a",
                "fastboot delete-logical-partition product_b",
                "fastboot delete-logical-partition system_a",
                "fastboot delete-logical-partition system_b",
                "fastboot delete-logical-partition system_ext_a",
                "fastboot delete-logical-partition system_ext_b",
                "fastboot delete-logical-partition vendor_a",
                "fastboot delete-logical-partition vendor_b",
                "fastboot create-logical-partition product_a 1",
                "fastboot create-logical-partition product_b 1",
                "fastboot create-logical-partition system_a 1",
                "fastboot create-logical-partition system_b 1",
                "fastboot create-logical-partition system_ext_a 1",
                "fastboot create-logical-partition system_ext_b 1",
                "fastboot create-logical-partition vendor_a 1",
                "fastboot create-logical-partition vendor_b 1",
                "fastboot flash product product.img",
                "fastboot flash system system.img",
                "fastboot flash system_ext system_ext.img",
                "fastboot flash vendor vendor.img",
                "fastboot reboot"
            ),
            commands.lineSequence().filter(String::isNotBlank).toList()
        )
    }

    @Test
    fun replacesSuperSparseChunkFlashesWithUnsuffixedRebuiltPartitionFlashes() {
        val steps = listOf(
            MotorolaFlashStep("flash", "boot", "boot.img", null),
            MotorolaFlashStep("flash", "super", "super.img_sparsechunk.0", null),
            MotorolaFlashStep("flash", "super", "super.img_sparsechunk.1", null),
            MotorolaFlashStep("oem", null, null, "fb_mode_clear")
        )

        val partitionSizes = mapOf(
            "product" to 4_096_000_000L,
            "system" to 819_200_000L,
            "system_ext" to 704_000_000L,
            "vendor" to 602_112_000L
        )
        val commands = MotorolaFlashScripts.renderCommands(steps, partitionSizes) {}
            .lineSequence()
            .filter(String::isNotBlank)
            .toList()

        assertEquals(
            listOf(
                "fastboot flash boot boot.img",
                "fastboot oem fb_mode_clear",
                "fastboot reboot fastboot",
                "fastboot delete-logical-partition product_a",
                "fastboot delete-logical-partition product_b",
                "fastboot delete-logical-partition system_a",
                "fastboot delete-logical-partition system_b",
                "fastboot delete-logical-partition system_ext_a",
                "fastboot delete-logical-partition system_ext_b",
                "fastboot delete-logical-partition vendor_a",
                "fastboot delete-logical-partition vendor_b",
                "fastboot create-logical-partition product_a 1",
                "fastboot create-logical-partition product_b 1",
                "fastboot create-logical-partition system_a 1",
                "fastboot create-logical-partition system_b 1",
                "fastboot create-logical-partition system_ext_a 1",
                "fastboot create-logical-partition system_ext_b 1",
                "fastboot create-logical-partition vendor_a 1",
                "fastboot create-logical-partition vendor_b 1",
                "fastboot flash product product.img",
                "fastboot flash system system.img",
                "fastboot flash system_ext system_ext.img",
                "fastboot flash vendor vendor.img",
                "fastboot reboot"
            ),
            commands
        )
    }
}
