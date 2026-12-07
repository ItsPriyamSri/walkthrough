package app.walkthrough

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.walkthrough.ui.SignInContent
import app.walkthrough.ui.SignInScreen
import app.walkthrough.ui.WalkthroughTheme
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AuthDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun signUpValidatesThenSubmits() {
        var calls = 0
        var signedIn = false
        compose.setContent {
            val config = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
            }
            CompositionLocalProvider(LocalConfiguration provides config) {
                WalkthroughTheme {
                    SignInContent({ email, password, creating ->
                        assertEquals("visitor@example.com", email)
                        assertEquals("Strong-test-42", password)
                        assertEquals(true, creating)
                        calls++
                    }, { signedIn = true })
                }
            }
        }
        compose.onNodeWithText("Descriptions, not valuations.").assertDoesNotExist()
        compose.onNodeWithText("Photos to workfiles, room by room.").assertDoesNotExist()
        compose.onNodeWithTag("authMode").performScrollTo().performClick()
        compose.onNodeWithText("Create account").assertIsDisplayed()
        compose.onNodeWithTag("signin").assertIsNotEnabled()
        screenshot("signup-light.png")
        fill("not-an-email", "short", "short")
        submit()
        compose.onNodeWithText("Enter a valid email address.").assertIsDisplayed()
        compose.onNodeWithTag("email").performTextReplacement(" visitor@example.com ")
        submit()
        compose.onNodeWithText("Use at least 6 characters for your password.").assertIsDisplayed()
        compose.onNodeWithTag("password").performTextReplacement("Strong-test-42")
        submit()
        compose.onNodeWithText("Passwords don't match.").assertIsDisplayed()
        assertEquals(0, calls)
        screenshot("signup-light-validation.png")
        compose.onNodeWithTag("confirmPassword").performTextReplacement("Strong-test-42")
        submit()
        compose.waitUntil(5_000) { signedIn }
        assertEquals(1, calls)
    }

    @Test fun switchingModesKeepsEmailButClearsPasswords() {
        compose.setContent { WalkthroughTheme { SignInContent({ _, _, _ -> }, {}) } }
        compose.onNodeWithTag("email").performTextInput("visitor@example.com")
        compose.onNodeWithTag("password").performTextInput("Old-password-42")
        compose.onNodeWithTag("authMode").performScrollTo().performClick()
        compose.onNodeWithTag("email").assertTextEquals("Email", "visitor@example.com")
        compose.onNodeWithTag("password").assertTextEquals("Password", "")
        compose.onNodeWithTag("confirmPassword").assertIsDisplayed()
        compose.onNodeWithTag("password").performTextInput("New-password-42")
        compose.onNodeWithTag("confirmPassword").performTextInput("New-password-42")
        compose.onNodeWithTag("authMode").performScrollTo().performClick()
        compose.onNodeWithTag("confirmPassword").assertDoesNotExist()
        compose.onNodeWithTag("password").assertTextEquals("Password", "")
        compose.onNodeWithText("Sign in").assertIsDisplayed()
    }

    @Test fun networkFailureCanBeRetried() {
        var calls = 0
        var signedIn = false
        compose.setContent {
            WalkthroughTheme {
                SignInContent({ _, _, creating ->
                    assertEquals(false, creating)
                    calls++
                    if (calls == 1) throw FirebaseNetworkException("offline")
                }, { signedIn = true })
            }
        }
        fill("visitor@example.com", "Strong-test-42")
        submit()
        compose.onNodeWithText("No connection. Check your network and try again.").assertIsDisplayed()
        compose.onNodeWithTag("signin").assertIsEnabled()
        submit()
        compose.waitUntil(5_000) { signedIn }
        assertEquals(2, calls)
    }

    @Test fun existingAccountOffersSignIn() {
        compose.setContent {
            WalkthroughTheme {
                SignInContent({ _, _, _ -> throw FirebaseAuthUserCollisionException("ERROR_EMAIL_ALREADY_IN_USE", "test") }, {})
            }
        }
        compose.onNodeWithTag("authMode").performScrollTo().performClick()
        fill("visitor@example.com", "Strong-test-42", "Strong-test-42")
        submit()
        compose.onNodeWithText("Couldn't create an account. Try signing in instead.").assertIsDisplayed()
        compose.onNodeWithTag("authMode").performScrollTo().performClick()
        compose.onNodeWithText("Couldn't create an account. Try signing in instead.").assertDoesNotExist()
        compose.onNodeWithText("Sign in").assertIsDisplayed()
    }

    @Test fun submissionDisablesFieldsAndModeSwitch() {
        val response = CompletableDeferred<Unit>()
        var calls = 0
        var signedIn = false
        compose.setContent {
            WalkthroughTheme {
                SignInContent({ _, _, _ -> calls++; response.await() }, { signedIn = true })
            }
        }
        fill("visitor@example.com", "Strong-test-42")
        submit()
        compose.onNodeWithTag("email").assertIsNotEnabled()
        compose.onNodeWithTag("password").assertIsNotEnabled()
        compose.onNodeWithTag("signin").assertIsNotEnabled()
        compose.onNodeWithTag("authMode").assertIsNotEnabled()
        compose.runOnIdle { response.complete(Unit) }
        compose.waitUntil(5_000) { signedIn }
        assertEquals(1, calls)
    }

    @Test fun restorationKeepsModeAndEmailButNotSecrets() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { WalkthroughTheme { SignInContent({ _, _, _ -> }, {}) } }
        compose.onNodeWithTag("authMode").performScrollTo().performClick()
        fill("visitor@example.com", "Strong-test-42", "Strong-test-42")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("email").assertTextEquals("Email", "visitor@example.com")
        compose.onNodeWithTag("password").assertTextEquals("Password", "")
        compose.onNodeWithTag("confirmPassword").assertTextEquals("Confirm password", "")
        compose.onNodeWithTag("signin").assertIsNotEnabled()
    }

    @Test fun signUpSupportsDarkThemeAndLargeText() {
        compose.setContent {
            val config = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            }
            CompositionLocalProvider(LocalConfiguration provides config, LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                WalkthroughTheme {
                    Box(Modifier.width(320.dp)) { SignInContent({ _, _, _ -> }, {}) }
                }
            }
        }
        compose.onNodeWithTag("authMode").performScrollTo().performClick()
        compose.onNodeWithTag("confirmPassword").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Create account").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("authMode").performScrollTo().assertIsDisplayed()
        screenshot("signup-dark-large-text.png")
    }

    @Test fun realFirebaseSignUpSignInAndPersistence() {
        assumeTrue("Opt in to creating and deleting a temporary Firebase account",
            InstrumentationRegistry.getArguments().getString("authSignup") == "true")
        val defaultAuth = FirebaseAuth.getInstance()
        val originalUid = defaultAuth.currentUser?.uid
        val appName = "signup-test-${UUID.randomUUID()}"
        var app = FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, appName)
        installAppCheck(app)
        var auth = FirebaseAuth.getInstance(app)
        val email = "walkthrough-test-${UUID.randomUUID()}@example.com"
        val password = "Wt-9!${UUID.randomUUID()}"
        var callbacks = 0
        try {
            compose.setContent { WalkthroughTheme { SignInScreen(auth = auth) { callbacks++ } } }
            compose.onNodeWithTag("authMode").performScrollTo().performClick()
            fill(email, password, password)
            screenshot("signup-device.png")
            submit()
            compose.waitUntil(60_000) { callbacks == 1 }
            val uid = auth.currentUser?.uid
            assertNotNull(uid)
            auth.signOut()
            compose.onNodeWithTag("authMode").performScrollTo().performClick()
            compose.onNodeWithTag("password").performTextInput(password)
            submit()
            compose.waitUntil(60_000) { callbacks == 2 }
            assertEquals(uid, auth.currentUser?.uid)
            app.delete()
            app = FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, appName)
            installAppCheck(app)
            auth = FirebaseAuth.getInstance(app)
            assertEquals(uid, auth.currentUser?.uid)
            assertEquals(originalUid, defaultAuth.currentUser?.uid)
        } finally {
            auth.currentUser?.let { Tasks.await(it.delete(), 30, TimeUnit.SECONDS) }
            auth.signOut()
            app.delete()
        }
    }

    private fun fill(email: String, password: String, confirmation: String? = null) {
        compose.onNodeWithTag("email").performScrollTo().performTextInput(email)
        compose.onNodeWithTag("password").performScrollTo().performTextInput(password)
        if (confirmation != null) compose.onNodeWithTag("confirmPassword").performScrollTo().performTextInput(confirmation)
    }

    private fun submit() {
        compose.onNodeWithTag("signin").performScrollTo().performClick()
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("Device screenshot unavailable")
        File(context.cacheDir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
