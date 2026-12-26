package com.example.auth

import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "AuthHelper"

sealed interface AuthResult {
    data class Success(val user: FirebaseUser) : AuthResult
    data object Cancelled : AuthResult
    data object NoSavedAccount : AuthResult
    data class Error(val message: String) : AuthResult
}

fun Context?.findActivity(): ComponentActivity? {
    var current = this
    while (current is ContextWrapper) {
        if (current is ComponentActivity) return current
        current = current.baseContext
    }
    return null
}

private suspend fun exchangeGoogleTokenWithFirebase(idToken: String): FirebaseUser {
    val credential = GoogleAuthProvider.getCredential(idToken, null)
    val result = Firebase.auth.signInWithCredential(credential).await()
    return result.user ?: error("Sign-in did not return an account.")
}

suspend fun attemptAutoSignIn(context: Context): AuthResult {
    val activity = context.findActivity() ?: return AuthResult.NoSavedAccount
    val serverClientId = context.getString(R.string.default_web_client_id)
    if (serverClientId.isBlank()) return AuthResult.NoSavedAccount

    val credentialManager = CredentialManager.create(context)
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(serverClientId)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    return try {
        val response = credentialManager.getCredential(activity, request)
        val credential = response.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
            AuthResult.Success(exchangeGoogleTokenWithFirebase(googleCred.idToken))
        } else {
            AuthResult.NoSavedAccount
        }
    } catch (_: NoCredentialException) {
        AuthResult.NoSavedAccount
    } catch (_: GetCredentialCancellationException) {
        AuthResult.Cancelled
    } catch (e: CancellationException) {
        throw e
    } catch (e: GetCredentialException) {
        Log.w(TAG, "Silent auto sign-in skipped: ${e.type}")
        AuthResult.NoSavedAccount
    } catch (e: Exception) {
        Log.w(TAG, "Silent auto sign-in failed", e)
        AuthResult.NoSavedAccount
    }
}

suspend fun signInWithGoogle(context: Context): AuthResult {
    val activity = context.findActivity()
        ?: return AuthResult.Error(context.getString(R.string.auth_error_unavailable))
    val serverClientId = context.getString(R.string.default_web_client_id)
    if (serverClientId.isBlank()) {
        return AuthResult.Error(context.getString(R.string.auth_error_unavailable))
    }

    val credentialManager = CredentialManager.create(context)
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    return try {
        val response = credentialManager.getCredential(activity, request)
        val credential = response.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
            AuthResult.Success(exchangeGoogleTokenWithFirebase(googleCred.idToken))
        } else {
            AuthResult.Error(context.getString(R.string.auth_error_failed))
        }
    } catch (_: GetCredentialCancellationException) {
        AuthResult.Cancelled
    } catch (e: CancellationException) {
        throw e
    } catch (_: NoCredentialException) {
        AuthResult.Error(context.getString(R.string.auth_error_no_account))
    } catch (e: GetCredentialException) {
        Log.e(TAG, "Credential Manager error: ${e.type} - ${e.message}", e)
        AuthResult.Error(context.getString(R.string.auth_error_failed))
    } catch (e: Exception) {
        Log.e(TAG, "Google sign-in failed", e)
        AuthResult.Error(context.getString(R.string.auth_error_failed))
    }
}

suspend fun signOutUser(
    context: Context,
    onBeforeSignOut: suspend () -> Unit = {}
) {
    withContext(NonCancellable) {
        runCatching { onBeforeSignOut() }
        runCatching {
            CredentialManager.create(context)
                .clearCredentialState(ClearCredentialStateRequest())
        }.onFailure { e ->
            Log.w(TAG, "Failed to clear credential state", e)
        }
        runCatching { Firebase.auth.signOut() }
            .onFailure { e -> Log.e(TAG, "Sign-out failed", e) }
    }
}

@Composable
fun GoogleSignInButton(
    isLoading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled && !isLoading,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.White,
            contentColor = Color(0xFF1F1F1F),
            disabledContainerColor = Color.White.copy(alpha = 0.65f),
            disabledContentColor = Color(0xFF1F1F1F).copy(alpha = 0.7f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("google_sign_in_button")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.5.dp,
                    color = Color(0xFF1F1F1F)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.auth_signing_in),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF1F5F9))
                ) {
                    Text(
                        text = "G",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = Color(0xFF4285F4)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.auth_sign_in_google),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}
