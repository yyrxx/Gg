package com.example.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.AppCheckProvider
import com.google.firebase.appcheck.AppCheckProviderFactory
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val RECAPTCHA_PLACEHOLDER = "recaptcha-site-key-pending-publish"

@Volatile
private var lastInitStatus: String = "uninitialized"

@Volatile
private var lastProviderStatus: String? = null

private class DiagnosticAppCheckProviderFactory(
    private val delegate: AppCheckProviderFactory
) : AppCheckProviderFactory {
    override fun create(firebaseApp: FirebaseApp): AppCheckProvider {
        val inner = delegate.create(firebaseApp)
        return AppCheckProvider {
            inner.token
                .addOnSuccessListener { token ->
                    lastProviderStatus = "tokenOk(len=${token.token.length})"
                }
                .addOnFailureListener { e ->
                    val detail = formatAppCheckException(e)
                    Log.e(TAG, "App Check provider token fetch failed: $detail", e)
                    val isBackoff = e.message?.contains("Too many attempts", ignoreCase = true) == true
                    if (!isBackoff || lastProviderStatus == null) {
                        lastProviderStatus = "error=$detail"
                    }
                }
        }
    }
}

private fun formatAppCheckException(e: Throwable): String {
    val base = "${e.javaClass.simpleName}: ${e.message.orEmpty()}"
    val cause = e.cause
    return if (cause != null && cause !== e) {
        "$base (cause: ${cause.javaClass.simpleName}: ${cause.message.orEmpty()})"
    } else {
        base
    }
}

/**
 * Configures Firebase App Check before any UI, ViewModel, or Firebase AI Logic call.
 * Uses the launch Intent debug token synchronously in debug builds and reCAPTCHA Enterprise in release.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    lastProviderStatus = null
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() ensures DebugAppCheckProviderFactory sees the token immediately.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
                lastInitStatus = "mode=debug, tokenExtra=present"
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
                lastInitStatus = "mode=debug, tokenExtra=missing"
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DiagnosticAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    val keyState = if (siteKey.contains(RECAPTCHA_PLACEHOLDER)) {
                        "placeholder"
                    } else {
                        "present(len=${siteKey.length})"
                    }
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        DiagnosticAppCheckProviderFactory(RecaptchaAppCheckProviderFactory.getInstance(siteKey))
                    )
                    lastInitStatus = "mode=release, siteKey=$keyState"
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    lastInitStatus = "mode=release, siteKey=blank"
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                lastInitStatus = "mode=release, siteKey=missing"
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        lastInitStatus = "initError=${formatAppCheckException(e)}"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

/**
 * Returns a concise LTR-isolated diagnostic line describing why Firebase App Check failed.
 * Prefers the first real provider exception captured before RetryManager backoff triggers.
 * Never logs or exposes token values.
 */
suspend fun diagnoseAppCheckFailure(): String {
    val recorded = lastProviderStatus
    val tokenResult = if (recorded != null) {
        recorded
    } else {
        withTimeoutOrNull(8_000L) {
            try {
                suspendCancellableCoroutine { cont ->
                    FirebaseAppCheck.getInstance().getAppCheckToken(false)
                        .addOnSuccessListener { token ->
                            if (cont.isActive) {
                                cont.resume("tokenOk(len=${token.token.length})")
                            }
                        }
                        .addOnFailureListener { e ->
                            if (cont.isActive) {
                                cont.resume("error=${formatAppCheckException(e)}")
                            }
                        }
                }
            } catch (e: Exception) {
                "error=${formatAppCheckException(e)}"
            }
        } ?: "error=timeout"
    }
    return "\u2066[$lastInitStatus; $tokenResult]\u2069"
}