package com.my.rpc.feature_profile.ui.login

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.my.rpc.feature_profile.getUserInfo
import com.my.rpc.preference.DiscordOAuth
import com.my.rpc.preference.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Opens the Discord authorization page in the browser (or the Discord
 * app) and completes the OAuth login with its redirect.
 *
 * The page opens outside this app, so passkey login works and this app
 * never sees the login page or its cookies. This activity has no UI
 * and stays below the browser while the page is open; the redirect
 * (discord-<application id>:/authorize/callback) brings it back.
 */
class OAuthLoginActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var loginPageOpened = false
    private var redirectHandled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            loginPageOpened = savedInstanceState.getBoolean(SAVED_LOGIN_PAGE_OPENED)
        }
        handleRedirect(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRedirect(intent)
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing || redirectHandled) return
        if (loginPageOpened) {
            // Back from the browser without a redirect: canceled.
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        loginPageOpened = true
        openLoginPage()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(SAVED_LOGIN_PAGE_OPENED, loginPageOpened)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun openLoginPage() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(DiscordOAuth.startAuthorization()))
        // Custom Tabs session extra: browsers that support it show the
        // page on top of this app; other browsers ignore it.
        val extras = Bundle()
        extras.putBinder(EXTRA_CUSTOM_TABS_SESSION, null)
        intent.putExtras(extras)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "ブラウザが見つかりませんでした", Toast.LENGTH_LONG).show()
            setResult(RESULT_CANCELED)
            finish()
        }
    }

    private fun handleRedirect(intent: Intent?) {
        val redirect = intent?.data ?: return
        if (!redirect.toString().startsWith(DiscordOAuth.REDIRECT_URI)) return
        // The redirect counts as the return from the browser, so
        // onResume must not treat it as a cancellation or open the
        // login page again (which would overwrite the saved state
        // before the exchange reads it).
        redirectHandled = true
        loginPageOpened = false
        scope.launch {
            val success = DiscordOAuth.completeAuthorization(redirect)
            if (!success) {
                Toast.makeText(
                    this@OAuthLoginActivity,
                    "Discordへのログインに失敗しました: ${DiscordOAuth.lastError ?: "不明"}",
                    Toast.LENGTH_LONG
                ).show()
                setResult(RESULT_CANCELED)
                finish()
                return@launch
            }
            // The token is saved either way; user info is best-effort
            // and must not hang the login if READY never arrives.
            var finished = false
            fun done() {
                if (finished) return
                finished = true
                setResult(RESULT_OK)
                finish()
            }
            getUserInfo(Prefs[Prefs.TOKEN, ""], onInfoSaved = { done() })
            launch {
                delay(15_000)
                done()
            }
        }
    }

    private companion object {
        const val EXTRA_CUSTOM_TABS_SESSION = "android.support.customtabs.extra.SESSION"
        const val SAVED_LOGIN_PAGE_OPENED = "login_page_opened"
    }
}
