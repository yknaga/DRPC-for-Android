package com.my.rpc.preference

import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Discord OAuth2 login (authorization code + PKCE, public client).
 *
 * Unlike the WebView login, which extracts the account token, this asks
 * the user to authorize this app in their browser (or the Discord app),
 * where passkey login works. The granted scope only allows showing a
 * presence, and the presence must belong to [APPLICATION_ID], the app
 * the user authorized.
 *
 * The access token is stored in [Prefs.TOKEN] as "Bearer <token>", so
 * the gateway identify and the REST calls work unchanged. Access tokens
 * expire after about 7 days and are refreshed with the refresh token.
 */
object DiscordOAuth {
    const val APPLICATION_ID = "1587984734447730894"
    const val REDIRECT_URI = "discord-$APPLICATION_ID:/authorize/callback"

    private const val AUTHORIZE_URL = "https://discord.com/oauth2/authorize"
    private const val TOKEN_URL = "https://discord.com/api/v10/oauth2/token"
    private const val REVOKE_URL = "https://discord.com/api/v10/oauth2/token/revoke"
    private const val SCOPES = "openid sdk.social_layer_presence"

    /** Refresh when the access token expires within this window. */
    private const val REFRESH_BEFORE_EXPIRY_MS = 24L * 60 * 60 * 1000
    private const val TIMEOUT_MS = 10_000

    private val mutex = Mutex()
    @Volatile private var lastForcedRefreshAt = 0L
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Starts an authorization and returns the URL to open in the
     * browser. The state and verifier are saved, since this app may be
     * stopped while the browser is open.
     */
    fun startAuthorization(): String {
        val verifier = randomBase64Url(32)
        val state = randomBase64Url(16)
        Prefs[Prefs.OAUTH_VERIFIER] = verifier
        Prefs[Prefs.OAUTH_STATE] = state
        return Uri.parse(AUTHORIZE_URL).buildUpon()
            .appendQueryParameter("client_id", APPLICATION_ID)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", codeChallenge(verifier))
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
            .toString()
    }

    /**
     * Exchanges the code of the login redirect for tokens and saves
     * them. Returns true on success.
     */
    /** Last token-endpoint error, for diagnosing login failures. */
    @Volatile
    var lastError: String? = null
        private set

    suspend fun completeAuthorization(redirect: Uri): Boolean = mutex.withLock {
        lastError = null
        val expectedState = Prefs[Prefs.OAUTH_STATE, ""]
        val verifier = Prefs[Prefs.OAUTH_VERIFIER, ""]
        // One attempt only, whatever happens.
        Prefs.remove(Prefs.OAUTH_STATE)
        Prefs.remove(Prefs.OAUTH_VERIFIER)
        if (expectedState.isEmpty() || expectedState != redirect.getQueryParameter("state")) {
            lastError = "state mismatch"
            return@withLock false
        }
        val code = redirect.getQueryParameter("code") ?: run {
            lastError = redirect.getQueryParameter("error") ?: "no code"
            return@withLock false
        }
        val tokens = requestTokens(
            mapOf(
                "grant_type" to "authorization_code",
                "code" to code,
                "redirect_uri" to REDIRECT_URI,
                "client_id" to APPLICATION_ID,
                "code_verifier" to verifier,
            )
        ) ?: return@withLock false
        saveTokens(tokens)
        true
    }

    /**
     * Refreshes the access token if it expires soon. Returns true if
     * the stored token changed, so callers can reconnect.
     */
    suspend fun refreshIfNeeded(force: Boolean = false): Boolean {
        if (!Prefs.isOAuthLogin()) {
            lastError = "not an OAuth login (no refresh token stored)"
            return false
        }
        lastError = null
        val expiresAt = Prefs[Prefs.OAUTH_TOKEN_EXPIRES_AT, 0L]
        if (!force && expiresAt - System.currentTimeMillis() > REFRESH_BEFORE_EXPIRY_MS) return false
        return mutex.withLock {
            if (force) {
                // A gateway 4004 can mean the token died before its
                // recorded expiry. Refresh once, but not in a loop if
                // the fresh token is rejected too.
                val now = System.currentTimeMillis()
                if (now - lastForcedRefreshAt < 5 * 60 * 1000) {
                    lastError = "forced refresh skipped (5-minute guard)"
                    return@withLock false
                }
            } else {
                // Re-check under the lock; another caller may have refreshed.
                val currentExpiry = Prefs[Prefs.OAUTH_TOKEN_EXPIRES_AT, 0L]
                if (currentExpiry - System.currentTimeMillis() > REFRESH_BEFORE_EXPIRY_MS) {
                    return@withLock false
                }
            }
            val refreshToken = Prefs[Prefs.OAUTH_REFRESH_TOKEN, ""]
            if (refreshToken.isEmpty()) {
                lastError = "stored refresh token is empty"
                return@withLock false
            }
            val tokens = requestTokens(
                mapOf(
                    "grant_type" to "refresh_token",
                    "refresh_token" to refreshToken,
                    "client_id" to APPLICATION_ID,
                )
            ) ?: return@withLock false
            saveTokens(tokens)
            if (force) lastForcedRefreshAt = System.currentTimeMillis()
            true
        }
    }

    /** Revokes the refresh token, invalidating the authorization. */
    suspend fun revoke() {
        val refreshToken = Prefs[Prefs.OAUTH_REFRESH_TOKEN, ""]
        if (refreshToken.isEmpty()) return
        withContext(Dispatchers.IO) {
            runCatching {
                postForm(
                    REVOKE_URL,
                    mapOf(
                        "token" to refreshToken,
                        "token_type_hint" to "refresh_token",
                        "client_id" to APPLICATION_ID,
                    )
                )
            }
        }
    }

    private data class Tokens(
        val accessToken: String,
        val refreshToken: String,
        val expiresInSeconds: Long,
    )

    private fun saveTokens(tokens: Tokens) {
        Prefs[Prefs.TOKEN] = "Bearer ${tokens.accessToken}"
        Prefs[Prefs.OAUTH_REFRESH_TOKEN] = tokens.refreshToken
        Prefs[Prefs.OAUTH_TOKEN_EXPIRES_AT] =
            System.currentTimeMillis() + tokens.expiresInSeconds * 1000
    }

    private suspend fun requestTokens(params: Map<String, String>): Tokens? =
        withContext(Dispatchers.IO) {
            runCatching {
                val (status, body) = postForm(TOKEN_URL, params)
                if (status != HttpURLConnection.HTTP_OK) {
                    // Discord error bodies carry an "error" /
                    // "error_description" pair and no secrets.
                    lastError = "HTTP $status: ${body.take(200)}"
                    return@runCatching null
                }
                val obj = json.parseToJsonElement(body).jsonObject
                val access = obj["access_token"]?.jsonPrimitive?.content
                if (access == null) {
                    lastError = "token response has no access_token"
                    return@runCatching null
                }
                // RFC 6749 section 6: a refresh response may omit a
                // new refresh token; the existing one stays valid.
                val refresh = obj["refresh_token"]?.jsonPrimitive?.content
                    ?: params["refresh_token"]
                if (refresh == null) {
                    lastError = "token response has no refresh_token"
                    return@runCatching null
                }
                val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull
                if (expiresIn == null) {
                    lastError = "token response has no expires_in"
                    return@runCatching null
                }
                Tokens(access, refresh, expiresIn)
            }.getOrElse { e ->
                lastError = "token request failed: ${e.javaClass.simpleName}: ${e.message}"
                null
            }
        }

    private fun postForm(url: String, params: Map<String, String>): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.doOutput = true
            connection.setRequestProperty(
                "Content-Type", "application/x-www-form-urlencoded"
            )
            val body = params.entries.joinToString("&") { (key, value) ->
                "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
            }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream
            else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            return status to text
        } finally {
            connection.disconnect()
        }
    }

    private fun randomBase64Url(bytes: Int): String {
        val buffer = ByteArray(bytes)
        SecureRandom().nextBytes(buffer)
        return Base64.encodeToString(
            buffer, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }

    private fun codeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(
            digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }
}
