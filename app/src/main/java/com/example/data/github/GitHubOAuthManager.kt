package com.example.data.github

import android.net.Uri
import android.util.Base64
import com.example.BuildConfig
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.Headers
import retrofit2.http.POST
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class GitHubDeviceCodeDto(
    @Json(name = "device_code") val deviceCode: String? = null,
    @Json(name = "user_code") val userCode: String? = null,
    @Json(name = "verification_uri") val verificationUri: String? = null,
    @Json(name = "expires_in") val expiresIn: Int = 900,
    @Json(name = "interval") val interval: Int = 5,
    @Json(name = "error") val error: String? = null,
    @Json(name = "error_description") val errorDescription: String? = null
)

data class GitHubAccessTokenDto(
    @Json(name = "access_token") val accessToken: String? = null,
    @Json(name = "token_type") val tokenType: String? = null,
    @Json(name = "scope") val scope: String? = null,
    @Json(name = "error") val error: String? = null,
    @Json(name = "error_description") val errorDescription: String? = null,
    @Json(name = "interval") val interval: Int? = null
)

data class DeviceAuthorizationChallenge(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int
)

interface GitHubOAuthApi {
    @Headers("Accept: application/json")
    @FormUrlEncoded
    @POST("login/device/code")
    suspend fun requestDeviceCode(
        @Field("client_id") clientId: String,
        @Field("scope") scope: String
    ): GitHubDeviceCodeDto

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @POST("login/oauth/access_token")
    suspend fun exchangeDeviceCode(
        @Field("client_id") clientId: String,
        @Field("device_code") deviceCode: String,
        @Field("grant_type") grantType: String = "urn:ietf:params:oauth:grant-type:device_code"
    ): GitHubAccessTokenDto

    @Headers("Accept: application/json")
    @FormUrlEncoded
    @POST("login/oauth/access_token")
    suspend fun exchangeAuthCode(
        @Field("client_id") clientId: String,
        @Field("client_secret") clientSecret: String?,
        @Field("code") code: String,
        @Field("redirect_uri") redirectUri: String,
        @Field("code_verifier") codeVerifier: String
    ): GitHubAccessTokenDto
}

/**
 * Handles real GitHub OAuth2 flows:
 * 1. Browser Authorization Code Flow with PKCE (S256) and 256-bit CSRF state verification
 * 2. OAuth2 Device Authorization Grant (RFC 8628, requires only GITHUB_CLIENT_ID)
 */
class GitHubOAuthManager(
    private val customClientIdProvider: () -> String? = { null }
) {

    private val secureRandom = SecureRandom()

    @Volatile
    private var pendingState: String? = null

    @Volatile
    private var pendingCodeVerifier: String? = null

    private val oauthApi: GitHubOAuthApi by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("Accept", "application/json")
                    .header("User-Agent", "DiffCraft-Android/1.0")
                    .build()
                chain.proceed(req)
            }
            .build()

        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()

        Retrofit.Builder()
            .baseUrl("https://github.com/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GitHubOAuthApi::class.java)
    }

    fun getConfiguredClientId(): String? {
        val custom = customClientIdProvider()?.trim().orEmpty()
        if (custom.isNotEmpty() && custom != PLACEHOLDER_CLIENT_ID) return custom
        val raw = BuildConfig.GITHUB_CLIENT_ID.trim()
        if (raw.isEmpty() || raw == PLACEHOLDER_CLIENT_ID) return null
        return raw
    }

    fun getConfiguredClientSecret(): String? {
        val raw = BuildConfig.GITHUB_CLIENT_SECRET.trim()
        if (raw.isEmpty() || raw == PLACEHOLDER_CLIENT_SECRET) return null
        return raw
    }

    fun isOAuthConfigured(): Boolean = getConfiguredClientId() != null

    /**
     * Generates a GitHub OAuth2 browser authorization URL with PKCE (S256) and CSRF state.
     */
    fun createBrowserAuthUri(): Result<Uri> {
        val clientId = getConfiguredClientId()
            ?: return Result.failure(
                IllegalStateException(
                    "GitHub OAuth2 is not configured yet. Add GITHUB_CLIENT_ID (and GITHUB_CLIENT_SECRET for classic OAuth apps) in the AI Studio Secrets panel."
                )
            )
        val state = generateRandomUrlSafeToken(32)
        val verifier = generateRandomUrlSafeToken(48)
        val challenge = sha256Base64Url(verifier)

        pendingState = state
        pendingCodeVerifier = verifier

        val uri = Uri.Builder()
            .scheme("https")
            .authority("github.com")
            .appendPath("login")
            .appendPath("oauth")
            .appendPath("authorize")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", OAUTH_SCOPES)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()

        return Result.success(uri)
    }

    /**
     * Validates the redirect callback URI (CSRF state match) and exchanges the auth code + PKCE verifier for an OAuth2 access token.
     */
    suspend fun completeBrowserAuthCallback(callbackUri: Uri): Result<Pair<String, String>> {
        if (callbackUri.scheme != REDIRECT_SCHEME || callbackUri.host != REDIRECT_HOST) {
            return Result.failure(IllegalArgumentException("Unexpected OAuth callback URI."))
        }
        val errorParam = callbackUri.getQueryParameter("error")
        if (!errorParam.isNullOrBlank()) {
            val desc = callbackUri.getQueryParameter("error_description") ?: errorParam
            clearPendingAuth()
            return Result.failure(IllegalStateException("GitHub authorization declined: $desc"))
        }

        val returnedState = callbackUri.getQueryParameter("state").orEmpty()
        val expectedState = pendingState
        val verifier = pendingCodeVerifier
        clearPendingAuth()

        if (expectedState.isNullOrBlank() || verifier.isNullOrBlank() || !constantTimeEquals(expectedState, returnedState)) {
            return Result.failure(
                SecurityException("OAuth state verification failed. Please restart GitHub sign-in.")
            )
        }

        val code = callbackUri.getQueryParameter("code").orEmpty()
        if (code.isBlank()) {
            return Result.failure(IllegalStateException("GitHub callback did not include an authorization code."))
        }

        val clientId = getConfiguredClientId()
            ?: return Result.failure(IllegalStateException("GITHUB_CLIENT_ID is missing."))

        return try {
            val response = oauthApi.exchangeAuthCode(
                clientId = clientId,
                clientSecret = getConfiguredClientSecret(),
                code = code,
                redirectUri = REDIRECT_URI,
                codeVerifier = verifier
            )
            val token = response.accessToken
            if (!token.isNullOrBlank()) {
                Result.success(token to (response.scope ?: OAUTH_SCOPES))
            } else {
                val msg = response.errorDescription ?: response.error
                    ?: "GitHub token exchange failed. Verify GITHUB_CLIENT_SECRET or use Device Flow."
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Failed to exchange GitHub OAuth code.", e))
        }
    }

    /**
     * Initiates GitHub OAuth2 Device Authorization Flow (requires only GITHUB_CLIENT_ID; no client secret).
     */
    suspend fun startDeviceAuthorization(): Result<DeviceAuthorizationChallenge> {
        val clientId = getConfiguredClientId()
            ?: return Result.failure(
                IllegalStateException(
                    "GitHub OAuth2 is not configured yet. Add GITHUB_CLIENT_ID in the AI Studio Secrets panel and enable Device Flow on your GitHub OAuth App."
                )
            )
        return try {
            val dto = oauthApi.requestDeviceCode(clientId = clientId, scope = OAUTH_SCOPES)
            val deviceCode = dto.deviceCode
            val userCode = dto.userCode
            val verificationUri = dto.verificationUri
            if (!deviceCode.isNullOrBlank() && !userCode.isNullOrBlank() && !verificationUri.isNullOrBlank()) {
                Result.success(
                    DeviceAuthorizationChallenge(
                        deviceCode = deviceCode,
                        userCode = userCode,
                        verificationUri = verificationUri,
                        expiresInSeconds = dto.expiresIn.coerceIn(60, 1800),
                        intervalSeconds = dto.interval.coerceIn(5, 30)
                    )
                )
            } else {
                val msg = dto.errorDescription ?: dto.error
                    ?: "GitHub Device Flow could not start. Ensure 'Enable Device Flow' is checked in your GitHub App settings."
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Failed to start GitHub Device Flow.", e))
        }
    }

    /**
     * Polls GitHub's OAuth2 token endpoint until the user approves the device code or it expires.
     */
    suspend fun pollDeviceAuthorization(challenge: DeviceAuthorizationChallenge): Result<Pair<String, String>> {
        val clientId = getConfiguredClientId()
            ?: return Result.failure(IllegalStateException("GITHUB_CLIENT_ID is missing."))

        var pollIntervalMs = challenge.intervalSeconds * 1000L
        val deadlineMs = System.currentTimeMillis() + (challenge.expiresInSeconds * 1000L)

        while (System.currentTimeMillis() < deadlineMs) {
            delay(pollIntervalMs)
            try {
                val dto = oauthApi.exchangeDeviceCode(
                    clientId = clientId,
                    deviceCode = challenge.deviceCode
                )
                val token = dto.accessToken
                if (!token.isNullOrBlank()) {
                    return Result.success(token to (dto.scope ?: OAUTH_SCOPES))
                }
                when (dto.error) {
                    "authorization_pending" -> continue
                    "slow_down" -> {
                        val nextInterval = dto.interval
                        pollIntervalMs = if (nextInterval != null && nextInterval > 0) {
                            nextInterval * 1000L
                        } else {
                            pollIntervalMs + 5000L
                        }
                    }
                    "expired_token" -> {
                        return Result.failure(IllegalStateException("GitHub device code expired. Please start again."))
                    }
                    "access_denied" -> {
                        return Result.failure(IllegalStateException("GitHub authorization was cancelled by the user."))
                    }
                    else -> {
                        return Result.failure(
                            IllegalStateException(dto.errorDescription ?: dto.error ?: "GitHub OAuth polling failed.")
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return Result.failure(IllegalStateException(e.localizedMessage ?: "Network error while polling GitHub OAuth.", e))
            }
        }
        return Result.failure(IllegalStateException("GitHub device authorization timed out. Please try again."))
    }

    fun clearPendingAuth() {
        pendingState = null
        pendingCodeVerifier = null
    }

    private fun generateRandomUrlSafeToken(numBytes: Int): String {
        val bytes = ByteArray(numBytes)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        val aBytes = a.toByteArray(Charsets.UTF_8)
        val bBytes = b.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(aBytes, bBytes)
    }

    companion object {
        const val REDIRECT_SCHEME = "diffcraft"
        const val REDIRECT_HOST = "oauth"
        const val REDIRECT_URI = "diffcraft://oauth/github"
        const val OAUTH_SCOPES = "repo read:user"
        private const val PLACEHOLDER_CLIENT_ID = "YOUR_GITHUB_CLIENT_ID"
        private const val PLACEHOLDER_CLIENT_SECRET = "YOUR_GITHUB_CLIENT_SECRET"
    }
}
