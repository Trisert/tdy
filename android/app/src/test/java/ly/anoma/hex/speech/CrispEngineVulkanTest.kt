package ly.anoma.hex.speech

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrispEngineVulkanTest {
    private val fast = "Features\t: fp asimd asimdhp asimddp i8mm\n"

    @Test fun vulkanNeedsTheFastCpuFeaturesAndTheMeasuredGpu() {
        assertTrue(CrispEngine.vulkanSupported(fast, "s5e9945", "erd9945"))
        assertTrue(CrispEngine.vulkanSupported(fast, "s5e9945", "other"))
        assertTrue(CrispEngine.vulkanSupported(fast, "other", "erd9945"))
        assertFalse(CrispEngine.vulkanSupported(fast, "qcom", "kalama"))
    }

    @Test fun vulkanIsNotOfferedWithoutI8mm() {
        assertFalse(CrispEngine.vulkanSupported("Features\t: fp asimd asimdhp asimddp\n", "s5e9945", "erd9945"))
    }
}
