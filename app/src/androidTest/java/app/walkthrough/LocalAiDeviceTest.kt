package app.walkthrough

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalConfiguration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import android.content.pm.ActivityInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.walkthrough.ui.ModelSettingsContent
import app.walkthrough.ui.NewAssignmentScreen
import app.walkthrough.ui.SignInScreen
import app.walkthrough.ai.ModelProblem
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.walkthrough.ai.CardDescriber
import app.walkthrough.ai.DescribeResult
import app.walkthrough.ai.LlamaEngine
import app.walkthrough.ai.ModelBackend
import app.walkthrough.ai.ModelRouter
import app.walkthrough.ai.ModelState
import app.walkthrough.ai.ModelStore
import app.walkthrough.ai.Prompts
import app.walkthrough.ai.WorkfileDraft
import app.walkthrough.ai.WorkfileResult
import app.walkthrough.ai.WorkfileWriter
import app.walkthrough.ui.ModelSettingsScreen
import app.walkthrough.ui.WalkthroughTheme
import java.io.File
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalAiDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val store get() = (context.applicationContext as WalkthroughApp).modelStore

    @Test fun downloadAndRunLocalVisionAndWorkfile() {
        assumeTrue("Opt in to a 520 MiB model download", InstrumentationRegistry.getArguments().getString("modelDownload") == "true")
        compose.setContent {
            val view = LocalView.current
            DisposableEffect(view) {
                val previous = view.keepScreenOn
                view.keepScreenOn = true
                onDispose { view.keepScreenOn = previous }
            }
            WalkthroughTheme { ModelSettingsScreen(store, onBack = {}) }
        }
        compose.waitUntil(30_000) { store.state.value != ModelState.Checking }
        if (!store.isReady()) {
            compose.onNodeWithText(if (store.state.value is ModelState.Missing && !(store.state.value as ModelState.Missing).interrupted)
                "Download · 520 MiB" else "Retry setup").performScrollTo().performClick()
            compose.waitUntil(60_000) { store.state.value is ModelState.Downloading || store.state.value is ModelState.Error }
            assertFalse("Download connection failed: ${store.state.value}", store.state.value is ModelState.Error)
            screenshot("model-downloading.png")
            compose.onNodeWithText("Cancel download").performScrollTo().performClick()
            compose.waitUntil(30_000) { store.state.value == ModelState.Cancelled }
            compose.onNodeWithText("Retry setup").performScrollTo().performClick()
            compose.waitUntil(1_200_000) { store.isReady() || store.state.value is ModelState.Error }
        }
        assertEquals(ModelState.Ready, store.state.value)
        screenshot("model-ready.png")
        runBlocking {
            val freshStore = ModelStore(context)
            withTimeout(30_000) { freshStore.state.first { it != ModelState.Checking } }
            assertTrue("Model must survive store recreation", freshStore.isReady())
            val engine = LlamaEngine(store.directory)
            val backend = object : ModelBackend {
                override val modelName = "SmolVLM-500M-Instruct-Q8_0"
                override suspend fun generate(prompt: String, image: ByteArray?, maxTokens: Int, workfile: WorkfileDraft?): String =
                    engine.generate(prompt, image, minOf(maxTokens, 1024),
                        if (image == null) LlamaEngine.OutputSchema.WORKFILE else LlamaEngine.OutputSchema.CARD, workfile)
            }
            val router = ModelRouter({ backend }, null)
            val bitmap = Bitmap.createBitmap(384, 384, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).apply {
                drawColor(Color.WHITE)
                drawCircle(192f, 192f, 120f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED })
            }
            val started = SystemClock.elapsedRealtime()
            val card = try { CardDescriber(router).describe(bitmap, null) } finally { bitmap.recycle() }
            report("visionMs", SystemClock.elapsedRealtime() - started)
            assertTrue("Expected local vision success, got $card", card is DescribeResult.Success)
            card as DescribeResult.Success
            assertEquals("ON_DEVICE", card.path)
            assertTrue("Expected the synthetic circle, got ${card.suggestion}",
                card.suggestion.objectName.contains("circle", ignoreCase = true))
            val workfileStart = SystemClock.elapsedRealtime()
            val workfile = WorkfileWriter(router).write("Estate inventory",
                listOf(Prompts.RoomPrompt("room-1", "Study")),
                listOf(Prompts.CardPrompt("card-1", "room-1", "Wooden chair", "Wood", null, "Scratches on legs", "")))
            report("workfileMs", SystemClock.elapsedRealtime() - workfileStart)
            assertTrue("Expected local workfile success, got $workfile", workfile is WorkfileResult.Success)
            assertEquals("ON_DEVICE", (workfile as WorkfileResult.Success).path)
            assertEquals("card-1", workfile.draft.rooms.single().items.single().cardId)
            assertTrue(workfile.draft.rooms.single().items.single().description.contains("Scratches", ignoreCase = true))
            val studyId = "94a2643e-1f48-45d4-a914-7ee9a3928499"
            val hallId = "222165d3-aa7e-46da-9253-265c3eedcb03"
            val chairId = "ca04fc2a-4b97-44c0-a4e7-76545112456f"
            val lampId = "1c965bcd-aa73-41a3-89d3-a6bdf554efde"
            val vaseId = "d38c3a9a-4a36-47ab-a9b0-82a45ba1bc13"
            val multiStarted = SystemClock.elapsedRealtime()
            val multiRoom = WorkfileWriter(router).write("Estate inventory",
                listOf(Prompts.RoomPrompt(studyId, "Study"), Prompts.RoomPrompt(hallId, "Hall")),
                listOf(
                    Prompts.CardPrompt(chairId, studyId, "Wooden chair", "Wood", null, "Scratches on legs", ""),
                    Prompts.CardPrompt(lampId, hallId, "Table lamp", "Brass", null, "Dent on base", ""),
                    Prompts.CardPrompt(vaseId, hallId, "Vase", "Ceramic", null, "Chip on rim", ""),
                ))
            report("multiRoomMs", SystemClock.elapsedRealtime() - multiStarted)
            assertTrue("Expected local multi-room workfile, got $multiRoom", multiRoom is WorkfileResult.Success)
            assertEquals(setOf(chairId, lampId, vaseId), (multiRoom as WorkfileResult.Success).draft.rooms.flatMap { it.items }.map { it.cardId }.toSet())
            val cancelled = launch { engine.generate("Return a JSON object describing a chair.", null, 512) }
            delay(100)
            withTimeout(10_000) { cancelled.cancelAndJoin() }
            val recovered = engine.generate("Return JSON: {\"objectName\":\"chair\"}", null, 64)
            assertTrue(recovered.contains("objectName"))
        }
    }

    @Test fun settingsSupportsDarkTheme() {
        compose.setContent {
            val config = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            }
            CompositionLocalProvider(LocalConfiguration provides config) {
                WalkthroughTheme { ModelSettingsScreen(store, onBack = {}) }
            }
        }
        compose.waitUntil(30_000) { store.state.value != ModelState.Checking }
        screenshot("model-dark.png")
    }

    @Test fun settingsLightThemeActionsAndDetails() {
        val state = mutableStateOf<ModelState>(ModelState.Missing())
        var back = false
        compose.setContent {
            val config = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
            }
            CompositionLocalProvider(LocalConfiguration provides config) {
                WalkthroughTheme {
                    ModelSettingsContent(state.value,
                        onDownload = { state.value = ModelState.Downloading(260L * 1024 * 1024, 520L * 1024 * 1024, 1) },
                        onCancel = { state.value = ModelState.Cancelled }, onBack = { back = true })
                }
            }
        }
        compose.onNodeWithText("Download · 520 MiB").assertIsDisplayed()
        compose.onNodeWithText("Allow 552 MiB", substring = true).assertDoesNotExist()
        screenshot("settings-light-missing.png")
        compose.onNodeWithText("Download · 520 MiB").performClick()
        compose.onNodeWithText("50% · 260 / 520 MiB").assertIsDisplayed()
        compose.onNodeWithText("Cancel download").performClick()
        compose.onNodeWithText("Download cancelled").assertIsDisplayed()
        compose.onNodeWithText("Retry setup").performClick()
        compose.onNodeWithText("Cancel download").assertIsDisplayed()
        compose.runOnIdle { state.value = ModelState.Error(ModelProblem.NO_SPACE) }
        compose.onNodeWithText("Free up 552 MiB, then retry.").assertIsDisplayed()
        compose.onNodeWithText("Retry setup").assertIsDisplayed()
        compose.runOnIdle { state.value = ModelState.Ready }
        compose.onNodeWithText("Ready").assertIsDisplayed()
        screenshot("settings-light-ready.png")
        compose.onNodeWithText("Setup & privacy").performScrollTo().performClick()
        compose.onNodeWithText("Allow 552 MiB", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Setup & privacy").performScrollTo().performClick()
        compose.onNodeWithText("Allow 552 MiB", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        assertTrue(back)
    }

    @Test fun settingsSupportsSmallWidthAndLargeText() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                WalkthroughTheme {
                    Box(Modifier.width(320.dp)) {
                        ModelSettingsContent(ModelState.Missing(), {}, {}, {})
                    }
                }
            }
        }
        compose.onNodeWithText("Download · 520 MiB").performScrollTo().assertIsDisplayed()
        screenshot("settings-large-text.png")
        compose.onNodeWithText("Setup & privacy").performScrollTo().performClick()
        compose.onNodeWithText("Local AI does not upload", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun settingsSupportsLandscape() {
        val original = compose.activity.requestedOrientation
        try {
            compose.runOnUiThread { compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            compose.waitUntil(10_000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
            compose.setContent { WalkthroughTheme { ModelSettingsContent(ModelState.Missing(), {}, {}, {}) } }
            compose.onNodeWithText("Download · 520 MiB").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Setup & privacy").performScrollTo().performClick()
            compose.onNodeWithText("Local AI does not upload", substring = true).performScrollTo().assertIsDisplayed()
            screenshot("settings-landscape.png")
        } finally {
            compose.runOnUiThread { compose.activity.requestedOrientation = original }
        }
    }

    @Test fun signInIsCompact() {
        compose.setContent { WalkthroughTheme { SignInScreen {} } }
        compose.onNodeWithText("Email").assertIsDisplayed()
        compose.onNodeWithText("Password").assertIsDisplayed()
        compose.onNodeWithText("Sign in").assertIsDisplayed()
        screenshot("signin-compact.png")
    }

    @Test fun newVisitPurposeSelection() {
        val app = context.applicationContext as WalkthroughApp
        compose.setContent { WalkthroughTheme { NewAssignmentScreen(app.repo, app.localStore, {}, {}) } }
        compose.onNodeWithText("Matter name").performTextInput("Sample visit")
        compose.onNodeWithText("Donation").performScrollTo().performClick()
        compose.onNodeWithText("Donation").assertIsSelected()
        compose.onNodeWithText("Start visit").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Client name").assertDoesNotExist()
        compose.runOnUiThread {
            val window = compose.activity.window
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        compose.waitUntil(5_000) {
            androidx.core.view.ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == false
        }
        screenshot("new-visit-compact.png")
        compose.onNodeWithText("Client details (optional)").performScrollTo().performClick()
        compose.onNodeWithText("Client name").performScrollTo().performTextInput("Sample client")
        compose.onNodeWithText("Client details (optional)").performScrollTo().performClick()
        compose.onNodeWithText("Client name").assertDoesNotExist()
        compose.onNodeWithText("Client details (optional)").performClick()
        compose.onNodeWithText("Sample client").performScrollTo().assertIsDisplayed()
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("Device screenshot unavailable")
        File(context.cacheDir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun report(key: String, value: Long) {
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString(key, value.toString()) })
    }
}
