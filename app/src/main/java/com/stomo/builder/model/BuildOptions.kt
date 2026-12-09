package com.stomo.builder.model

import java.io.Serializable

enum class OutputFilesystem {
    AUTOMATIC,
    EROFS,
    EXT4,
    F2FS
}

enum class ErofsCompression(val romtoolValue: String) {
    LZ4HC("lz4hc"),
    LZ4("lz4"),
    LZMA("lzma")
}

enum class ImageContainerFormat {
    RAW,
    SPARSE
}

enum class ImageSizeMode {
    AUTOMATIC,
    ORIGINAL
}

enum class VbmetaPatchMode(val romtoolValue: String) {
    VERITY("verity"),
    VERIFICATION("verification"),
    BOTH("both")
}

internal fun sanitizeMaintainerName(value: String): String =
    value.filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-' }

data class BuildOptions(
    val outputFilesystem: OutputFilesystem = OutputFilesystem.AUTOMATIC,
    val erofsCompression: ErofsCompression = ErofsCompression.LZ4HC,
    val erofsLevel: Int = 8,
    val imageContainerFormat: ImageContainerFormat = ImageContainerFormat.SPARSE,
    val imageSizeMode: ImageSizeMode = ImageSizeMode.AUTOMATIC,
    val ext4ReadOnly: Boolean = true,
    val ext4Shrink: Boolean = false,
    val maintainer: String = "",
    val patchScreenCapture: Boolean = true,
    val patchGamesSpoof: Boolean = true,
    val patchDowngrade: Boolean = true,
    val patchSignatureInstall: Boolean = true,
    val patchRuntimeTrust: Boolean = true,
    val patchReinstallAuto: Boolean = true,
    val enableDebloater: Boolean = true,
    val debloatCarrier: Boolean = true,
    val optBuildProp: Boolean = true,
    val optSysconfig: Boolean = true,
    val optXmlGames: Boolean = true,
    val optRemoveOemCrypto: Boolean = true,
    val fixWallpapers: Boolean = true,
    val patchVbmeta: Boolean = true,
    val vbmetaPatchMode: VbmetaPatchMode = VbmetaPatchMode.BOTH
) : Serializable {
    init {
        require(erofsLevel in 0..9) { "EROFS compression level must be between 0 and 9." }
    }

    fun toEnvironmentMap(): Map<String, String> = mapOf(
        "PATCH_CAPTURA_TELA" to if (patchScreenCapture) "1" else "0",
        "PATCH_GAMES_SPOOF" to if (patchGamesSpoof) "1" else "0",
        "PATCH_DOWNGRADE" to if (patchDowngrade) "1" else "0",
        "PATCH_ASSINATURA" to if (patchSignatureInstall) "1" else "0",
        "PATCH_CONFIANCA_RUNTIME" to if (patchRuntimeTrust) "1" else "0",
        "PATCH_REINSTALL_SIG_AUTO" to if (patchReinstallAuto) "1" else "0",
        "OPT_DEBLOAT_CARRIER" to if (debloatCarrier) "1" else "0",
        "OPT_BUILD_PROP" to if (optBuildProp) "1" else "0",
        "OPT_SYSCONFIG" to if (optSysconfig) "1" else "0",
        "OPT_XML_GAMES" to if (optXmlGames) "1" else "0",
        "OPT_REMOVE_OEMCRYPTO" to if (optRemoveOemCrypto) "1" else "0"
    )

    fun shouldRebuildImage(partition: String): Boolean {
        val partitionName = partition.removeSuffix("_a")
        require(partitionName in setOf("product", "system", "system_ext", "vendor")) {
            "Unknown image partition: $partition"
        }
        return true
    }
}
