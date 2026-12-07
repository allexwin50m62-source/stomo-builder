package com.stomo.builder.engine

import com.stomo.builder.model.BuildOptions
import java.io.File
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PatchScriptConfiguratorTest {
    private val source = """
        BASE_DIR="/data/DNA" # ROM extraida
        HEAP_SERVICES="-Xmx512m" # services
        HEAP_FRAMEWORK="-Xmx768m" # framework
        PATCH_CAPTURA_TELA=1 # capture
        PATCH_GAMES_SPOOF=1 # games
        PATCH_DOWNGRADE=1 # downgrade
        PATCH_ASSINATURA=1 # signature
        PATCH_ASSINATURA_FRAMEWORK=0 # framework signature
        PATCH_CONFIANCA_RUNTIME=1 # runtime
        BYPASS_PACKAGES="" # packages
        PATCH_REINSTALL_SIG_AUTO=1 # reinstall
        LIMPAR_CACHE_COMPILADA=0 # cache
        LIMPAR_CACHE_FRAMEWORK=0 # framework cache
        EXCLUDE_CAPTURA="motorola/wrap/" # excludes
        MODO_CHECK=0
        echo "script body"
    """.trimIndent()

    @Test
    fun appliesSafeDefaultsAndPreservesBody() {
        val configured = PatchScriptConfigurator.configure(
            source,
            BuildOptions(),
            File("/data/work/rom")
        )

        assertTrue(configured.contains("BASE_DIR='/data/work/rom' # ROM extraida"))
        assertTrue(configured.contains("HEAP_SERVICES='-Xmx512m' # services"))
        assertTrue(configured.contains("HEAP_FRAMEWORK='-Xmx768m' # framework"))
        assertTrue(configured.contains("PATCH_CAPTURA_TELA='0'"))
        assertTrue(configured.contains("PATCH_GAMES_SPOOF='0'"))
        assertTrue(configured.contains("PATCH_DOWNGRADE='0'"))
        assertTrue(configured.contains("PATCH_ASSINATURA='0'"))
        assertTrue(configured.contains("PATCH_CONFIANCA_RUNTIME='0'"))
        assertTrue(configured.contains("PATCH_REINSTALL_SIG_AUTO='0'"))
        assertTrue(configured.contains("PATCH_ASSINATURA_FRAMEWORK='0'"))
        assertTrue(configured.contains("BYPASS_PACKAGES=''"))
        assertTrue(configured.contains("LIMPAR_CACHE_COMPILADA='0'"))
        assertTrue(configured.contains("LIMPAR_CACHE_FRAMEWORK='0'"))
        assertTrue(configured.contains("EXCLUDE_CAPTURA='motorola/wrap/'"))
        assertTrue(configured.contains("MODO_CHECK='0'"))
        assertTrue(configured.endsWith("echo \"script body\""))
    }

    @Test
    fun mapsIndependentOptionsAndValues() {
        val configured = PatchScriptConfigurator.configure(
            source,
            BuildOptions(
                patchRuntimeTrust = false,
                patchReinstallAuto = true,
                patchGamesSpoof = false,
                bypassPackages = "com.example.first com.example.second",
                cleanCompiledCache = true,
                cleanFrameworkCache = true,
                excludeCapture = "vendor/ignored/ system/ignored/",
                servicesHeap = "-Xmx1g",
                frameworkHeap = "-Xmx2g",
                patchCheckOnly = true
            ),
            File("/data/work/rom")
        )

        assertTrue(configured.contains("PATCH_GAMES_SPOOF='0'"))
        assertTrue(configured.contains("PATCH_CONFIANCA_RUNTIME='0'"))
        assertTrue(configured.contains("PATCH_REINSTALL_SIG_AUTO='1'"))
        assertTrue(configured.contains("BYPASS_PACKAGES='com.example.first com.example.second'"))
        assertTrue(configured.contains("LIMPAR_CACHE_COMPILADA='1'"))
        assertTrue(configured.contains("LIMPAR_CACHE_FRAMEWORK='1'"))
        assertTrue(configured.contains("EXCLUDE_CAPTURA='vendor/ignored/ system/ignored/'"))
        assertTrue(configured.contains("HEAP_SERVICES='-Xmx1g'"))
        assertTrue(configured.contains("HEAP_FRAMEWORK='-Xmx2g'"))
        assertTrue(configured.contains("MODO_CHECK='1'"))
    }

    @Test
    fun configuresTheBundledScriptWithoutChangingPatchMethods() {
        val scriptFile = listOf(
            File("src/main/assets/scripts/00-patch_stomo_unificado.sh"),
            File("app/src/main/assets/scripts/00-patch_stomo_unificado.sh")
        ).firstOrNull { it.isFile }
            ?: error("Bundled unified patch script is missing.")
        val original = scriptFile.readText()
        val configured = PatchScriptConfigurator.configure(
            original,
            BuildOptions(patchGamesSpoof = false),
            File("/data/STOMO/workspace/extracted")
        )

        assertTrue(original.contains("BASE_DIR=\"/data/DNA\""))
        assertTrue(configured.contains("BASE_DIR='/data/STOMO/workspace/extracted'"))
        assertTrue(configured.contains("PATCH_GAMES_SPOOF='0'"))
        assertTrue(configured.contains("GamesPropsUtils;->setProps"))
        assertTrue(configured.contains("GamesPropsConfig"))
    }

    @Test
    fun rejectsInvalidHeapValues() {
        assertThrows(IllegalArgumentException::class.java) {
            PatchScriptConfigurator.configure(
                source,
                BuildOptions(servicesHeap = "512m; echo unsafe"),
                File("/data/work/rom")
            )
        }
    }
}
