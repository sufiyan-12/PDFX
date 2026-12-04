package com.utilityapps.pdfx.data.cloud

import org.json.JSONObject

/** Shared PKCE/token plumbing; subclasses add the storage API. */
abstract class OAuthProvider(protected val mgr: CloudManager) : CloudProvider {
    protected abstract val authEndpoint: String
    protected abstract val tokenEndpoint: String
    protected abstract val scope: String
    internal fun scopes() = scope.split(' ')
    protected open val extraAuth: Array<Pair<String, String>> = emptyArray()
    /** (stable user id, display label) for a fresh access token. */
    internal abstract fun profile(access: String): Pair<String, String>

    private val clientId get() = CloudConfig.clientId(kind)

    internal fun authorizeUrl(state: String, challenge: String) = "$authEndpoint?" + form(
        "client_id" to clientId, "response_type" to "code", "redirect_uri" to CloudConfig.redirectUri(kind), "scope" to scope,
        "state" to state, "code_challenge" to challenge, "code_challenge_method" to "S256", *extraAuth,
    )

    private fun token(vararg kv: Pair<String, String>): JSONObject =
        http("POST", tokenEndpoint, mapOf("Content-Type" to "application/x-www-form-urlencoded"), form("client_id" to clientId, *kv).toByteArray()).json()

    internal fun exchange(code: String, verifier: String) = token("grant_type" to "authorization_code", "code" to code,
        "redirect_uri" to CloudConfig.redirectUri(kind), "code_verifier" to verifier)
    internal fun refresh(refreshToken: String) = token("grant_type" to "refresh_token", "refresh_token" to refreshToken)

    protected fun auth(acc: CloudAccount) = mapOf("Authorization" to "Bearer ${mgr.accessToken(acc)}")
    protected fun json(acc: CloudAccount) = auth(acc) + ("Content-Type" to "application/json")
}
