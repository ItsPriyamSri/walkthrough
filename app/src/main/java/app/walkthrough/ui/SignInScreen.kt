@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.walkthrough.ui

import android.util.Patterns
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun SignInScreen(auth: FirebaseAuth = FirebaseAuth.getInstance(), onSignedIn: () -> Unit) {
    SignInContent(
        authenticate = { email, password, creatingAccount ->
            if (creatingAccount) auth.createUserWithEmailAndPassword(email, password).await()
            else auth.signInWithEmailAndPassword(email, password).await()
        },
        onSignedIn = onSignedIn,
    )
}

@Composable
internal fun SignInContent(
    authenticate: suspend (email: String, password: String, creatingAccount: Boolean) -> Unit,
    onSignedIn: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var creatingAccount by rememberSaveable { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val cs = MaterialTheme.colorScheme

    fun switchMode() {
        creatingAccount = !creatingAccount
        password = ""
        confirmation = ""
        error = null
        focusManager.clearFocus()
    }

    BackHandler(enabled = creatingAccount && !busy) { switchMode() }

    fun submit() {
        if (busy || email.isBlank() || password.isBlank()) return
        error = when {
            !Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() -> "Enter a valid email address."
            creatingAccount && password.length < 6 -> "Use at least 6 characters for your password."
            creatingAccount && password != confirmation -> "Passwords don't match."
            else -> null
        }
        if (error != null) return
        focusManager.clearFocus()
        busy = true
        scope.launch {
            try {
                authenticate(email.trim(), password, creatingAccount)
                password = ""
                confirmation = ""
                onSignedIn()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = when (e) {
                    is FirebaseAuthWeakPasswordException -> "Choose a stronger password. ${e.reason}"
                    is FirebaseAuthUserCollisionException -> "Couldn't create an account. Try signing in instead."
                    is FirebaseAuthInvalidUserException -> "Email or password is incorrect."
                    is FirebaseAuthInvalidCredentialsException -> if (creatingAccount) "Check your email and password." else "Email or password is incorrect."
                    is FirebaseNetworkException -> "No connection. Check your network and try again."
                    is FirebaseTooManyRequestsException -> "Too many attempts. Try again later."
                    else -> if (creatingAccount) "Couldn't create an account. Try again." else "Couldn't sign in. Try again."
                }
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(cs.surface)
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        ShapeIcon(MaterialShapes.Cookie9Sided, cs.primaryContainer, cs.onPrimaryContainer, Icons.Outlined.PhotoCamera,
            size = 64.dp, modifier = Modifier.padding(top = 40.dp, bottom = 24.dp))
        Text("Walkthrough", style = MaterialTheme.typography.headlineLarge, color = cs.onSurface)
        Spacer(Modifier.height(32.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppTextField(
                value = email,
                onValueChange = { email = it; error = null },
                label = "Email",
                enabled = !busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                modifier = Modifier.testTag("email").semantics { contentType = ContentType.EmailAddress },
            )
            AppTextField(
                value = password,
                onValueChange = { password = it; error = null },
                label = "Password",
                enabled = !busy,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password,
                    imeAction = if (creatingAccount) ImeAction.Next else ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.testTag("password").semantics {
                    contentType = if (creatingAccount) ContentType.NewPassword else ContentType.Password
                },
            )
            if (creatingAccount) {
                AppTextField(
                    value = confirmation,
                    onValueChange = { confirmation = it; error = null },
                    label = "Confirm password",
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.testTag("confirmPassword").semantics { contentType = ContentType.NewPassword },
                )
            }
            error?.let { ProblemCard(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            BigButton(
                text = when {
                    busy && creatingAccount -> "Creating account…"
                    busy -> "Signing in…"
                    creatingAccount -> "Create account"
                    else -> "Sign in"
                },
                onClick = ::submit,
                enabled = email.isNotBlank() && password.isNotBlank() && (!creatingAccount || confirmation.isNotBlank()),
                busy = busy,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("signin"),
            )
            TextButton(
                onClick = ::switchMode,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(bottom = 16.dp).testTag("authMode"),
            ) {
                Text(if (creatingAccount) "Already have an account? Sign in" else "New here? Sign up")
            }
        }
    }
}
