package app.walkthrough

import app.walkthrough.ai.WorkfileDraft
import app.walkthrough.ai.ModelBackend
import app.walkthrough.ai.ModelResult
import app.walkthrough.ai.ModelRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ModelRouterTest {
    private class Backend(val block: suspend () -> String = { "result" }) : ModelBackend {
        override val modelName = "test-model"
        var calls = 0
        var receivedPrompt: String? = null
        var receivedImage: ByteArray? = null
        var receivedWorkfile: WorkfileDraft? = null
        override suspend fun generate(prompt: String, image: ByteArray?, maxTokens: Int, workfile: WorkfileDraft?): String {
            calls++
            receivedPrompt = prompt
            receivedImage = image
            receivedWorkfile = workfile
            return block()
        }
    }

    @Test fun localSuccessNeverCallsCloud() = runTest {
        val local = Backend()
        val cloud = Backend()
        val result = ModelRouter({ local }, cloud).generate("prompt", byteArrayOf(1), 32, true) { it }
        assertEquals("ON_DEVICE", (result as ModelResult.Success).path)
        assertEquals(0, cloud.calls)
    }

    @Test fun missingLocalRequiresConsentBeforeUpload() = runTest {
        val cloud = Backend()
        val result = ModelRouter({ null }, cloud).generate("prompt", byteArrayOf(1), 32, false) { it }
        assertEquals(ModelResult.NeedsConsent, result)
        assertEquals(0, cloud.calls)
    }

    @Test fun localFailureRequiresConsentBeforeUpload() = runTest {
        val cloud = Backend()
        val result = ModelRouter({ Backend { error("local failed") } }, cloud)
            .generate("prompt", byteArrayOf(1), 32, false) { it }
        assertEquals(ModelResult.NeedsConsent, result)
        assertEquals(0, cloud.calls)
    }

    @Test fun invalidLocalOutputFallsBackWithConsent() = runTest {
        val cloud = Backend { "valid" }
        val result = ModelRouter({ Backend { "invalid" } }, cloud).generate("prompt", null, 32, true) {
            require(it == "valid")
            it
        }
        assertEquals("IN_CLOUD", (result as ModelResult.Success).path)
        assertEquals(1, cloud.calls)
    }

    @Test fun cancelledInferenceDoesNotUpload() = runTest {
        val cloud = Backend()
        try {
            ModelRouter({ Backend { throw CancellationException() } }, cloud).generate("p", null, 32, true) { it }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            assertEquals(0, cloud.calls)
        }
    }

    @Test fun acceptedFallbackDoesNotRepeatLocalInference() = runTest {
        val local = Backend()
        val cloud = Backend()
        val result = ModelRouter({ local }, cloud).generate("p", null, 32, true, cloudOnly = true) { it }
        assertEquals("IN_CLOUD", (result as ModelResult.Success).path)
        assertEquals(0, local.calls)
    }

    @Test fun evenCloudOnlyCannotBypassConsent() = runTest {
        val cloud = Backend()
        val result = ModelRouter({ null }, cloud).generate("p", null, 32, false, cloudOnly = true) { it }
        assertEquals(ModelResult.NeedsConsent, result)
        assertEquals(0, cloud.calls)
    }

    @Test fun noModelAndNoCloudGivesActionableFailure() = runTest {
        val result = ModelRouter({ null }, null).generate("p", null, 32, false) { it }
        assertEquals("ModelNotInstalled", (result as ModelResult.Failure).errorClass)
    }

    @Test fun oversizedWorkfileFallsBackWithoutTruncationOrPhotos() = runTest {
        val prompt = "kept card ".repeat(5000)
        val cloud = Backend()
        ModelRouter({ Backend { error("context exceeded") } }, cloud).generate(prompt, null, 2048, true) { it }
        assertEquals(prompt, cloud.receivedPrompt)
        assertNull(cloud.receivedImage)
    }

    @Test fun workfileStructureReachesBothBackends() = runTest {
        val local = Backend { error("context exceeded") }
        val cloud = Backend()
        val workfile = WorkfileDraft()
        ModelRouter({ local }, cloud).generate("p", null, 1024, true, workfile = workfile) { it }
        assertSame(workfile, local.receivedWorkfile)
        assertSame(workfile, cloud.receivedWorkfile)
    }

    @Test fun providerFailureDoesNotLeakResponseOrKey() = runTest {
        val cloud = Backend { error("secret prompt and API key") }
        val result = ModelRouter({ null }, cloud).generate("p", null, 32, true) { it }
        assertEquals("", (result as ModelResult.Failure).message)
    }
}
