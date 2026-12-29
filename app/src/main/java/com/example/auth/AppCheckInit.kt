package com.example.auth

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val APPCHECK_META_PREFS = "flow_appcheck_meta"
private const val KEY_EXPLICIT_DEBUG_TOKEN = "explicit_debug_token_saved"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val PENDING_RECAPTCHA_PLACEHOLDER = "recaptcha-site-key-pending-publish"

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val appCheck = FirebaseAppCheck.getInstance()
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val debugPrefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val metaPrefs = context.getSharedPreferences(APPCHECK_META_PREFS, Context.MODE_PRIVATE)

        // Debug token delivered via launch Intent (AI Studio emulator / instrumented runs)
        val intentDebugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
        if (BuildConfig.DEBUG && !intentDebugToken.isNullOrEmpty()) {
            // CRITICAL: synchronous commit() before DebugAppCheckProviderFactory reads it
            debugPrefs.edit()
                .putString(DEBUG_SECRET_KEY, intentDebugToken)
                .commit()
            metaPrefs.edit()
                .putBoolean(KEY_EXPLICIT_DEBUG_TOKEN, true)
                .commit()
            appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
            Log.d(TAG, "DebugAppCheckProviderFactory installed from explicit Intent token.")
            return
        }

        // Reuse previously persisted explicit Intent token across activity recreations
        val hasExplicitDebugToken = BuildConfig.DEBUG &&
            metaPrefs.getBoolean(KEY_EXPLICIT_DEBUG_TOKEN, false) &&
            !debugPrefs.getString(DEBUG_SECRET_KEY, null).isNullOrBlank()
        if (hasExplicitDebugToken) {
            appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
            Log.d(TAG, "DebugAppCheckProviderFactory installed from saved explicit token.")
            return
        }

        // Real device (including GitHub Actions app-debug.apk launched from home screen):
        // Use reCAPTCHA Enterprise attestation instead of an unregistered random debug UUID.
        val resId = context.resources.getIdentifier(
            RECAPTCHA_SITE_KEY_RES,
            "string",
            context.packageName
        )
        val siteKey = if (resId != 0) context.getString(resId).trim() else ""
        val hasValidRecaptchaKey = siteKey.isNotEmpty() && siteKey != PENDING_RECAPTCHA_PLACEHOLDER

        if (hasValidRecaptchaKey) {
            appCheck.installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance(siteKey)
            )
            Log.d(TAG, "RecaptchaAppCheckProviderFactory installed (debug=${BuildConfig.DEBUG}).")
        } else if (BuildConfig.DEBUG) {
            appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
            Log.w(TAG, "No explicit debug token and no valid recaptcha_site_key; falling back to DebugAppCheckProviderFactory.")
        } else {
            Log.e(TAG, "recaptcha_site_key resource missing or placeholder; App Check not installed.")
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
