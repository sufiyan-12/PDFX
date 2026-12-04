package com.utilityapps.pdfx.data.cloud

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/** Accounts + OAuth2 (authorization code with PKCE, system browser, custom-scheme redirect). Singleton so the redirect in MainActivity reaches it. */
class CloudManager private constructor(ctx: Context) {
    private val app = ctx.applicationContext
    // shortcut: tokens in app-private SharedPreferences (excluded from backup); move to Keystore-encrypted storage if you need it.
    private val p = app.getSharedPreferences("pdfx_cloud", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _accounts = MutableStateFlow(readAccounts())
    val accounts: StateFlow<List<CloudAccount>> get() = _accounts
    /** Last connect result for the UI (null = nothing to show). */
    val message = MutableStateFlow<String?>(null)

    private val providers: Map<CloudKind, OAuthProvider> = mapOf(
        CloudKind.GOOGLE to DriveProvider(this), CloudKind.DROPBOX to DropboxProvider(this), CloudKind.ONEDRIVE to OneDriveProvider(this),
    )
    fun provider(k: CloudKind): OAuthProvider = providers.getValue(k)

    private fun readAccounts() = runCatching {
        JSONArray(p.getString("accounts", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
            .map { CloudAccount(it.getString("id"), CloudKind.valueOf(it.getString("kind")), it.getString("name")) }
    }.getOrDefault(emptyList())

    private fun saveAccounts(l: List<CloudAccount>) {
        p.edit().putString("accounts", JSONArray(l.map { JSONObject().put("id", it.id).put("kind", it.kind.name).put("name", it.name) }).toString()).apply()
        _accounts.value = l
    }

    /**
     * Opens the provider's sign-in page in the browser. Returns an error text, or null when the flow started.
     * Google goes through Play services instead: [onConsent] gets the consent screen to launch; its result goes to [googleResult].
     */
    fun connect(from: Context, kind: CloudKind, onConsent: (PendingIntent) -> Unit): String? {
        if (!CloudConfig.configured(kind)) return "${kind.label} is not configured yet. Add the key in CloudConfig.kt."
        if (kind == CloudKind.GOOGLE) {
            googleAuth(null).addOnSuccessListener { r -> r.pendingIntent?.takeIf { r.hasResolution() }?.let(onConsent) ?: finishGoogle(r) }
                .addOnFailureListener { message.value = "${kind.label}: ${it.message}" }
            return null
        }
        val verifier = Base64.encodeToString(ByteArray(48).also { SecureRandom().nextBytes(it) }, B64)
        val state = Base64.encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) }, B64)
        val challenge = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()), B64)
        p.edit().putString("pending", JSONObject().put("kind", kind.name).put("state", state).put("verifier", verifier).toString()).apply()
        return runCatching {
            from.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(provider(kind).authorizeUrl(state, challenge))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        }.getOrElse { "No browser available." }
    }

    /** Called from MainActivity for com.utilityapps.pdfx:/oauth/<slug>?code=...&state=... */
    fun handleRedirect(uri: Uri) {
        val pending = runCatching { JSONObject(p.getString("pending", "")!!) }.getOrNull() ?: return
        p.edit().remove("pending").apply()
        val kind = CloudKind.valueOf(pending.getString("kind"))
        val code = uri.getQueryParameter("code")
        if (uri.getQueryParameter("state") != pending.getString("state") || code == null) { message.value = "${kind.label}: sign-in cancelled."; return }
        scope.launch {
            message.value = runCatching {
                val prov = provider(kind)
                val t = prov.exchange(code, pending.getString("verifier"))
                val (uid, name) = prov.profile(t.getString("access_token"))
                val acc = CloudAccount("${kind.slug}:$uid", kind, name)
                saveTokens(acc.id, t.getString("access_token"), t.optString("refresh_token"), t.optLong("expires_in", 3600))
                saveAccounts(_accounts.value.filter { it.id != acc.id } + acc)
                "Connected ${kind.label}: $name"
            }.getOrElse { "${kind.label}: ${it.message}" }
        }
    }

    private fun googleAuth(email: String?): Task<AuthorizationResult> = Identity.getAuthorizationClient(app).authorize(
        AuthorizationRequest.builder().setRequestedScopes(provider(CloudKind.GOOGLE).scopes().map(::Scope))
            .apply { if (email != null) setAccount(Account(email, "com.google")) }.build()
    )

    /** Result Intent of the Google consent screen launched from [connect]. */
    fun googleResult(data: android.content.Intent?) {
        runCatching { Identity.getAuthorizationClient(app).getAuthorizationResultFromIntent(data) }
            .onSuccess(::finishGoogle).onFailure { message.value = "${CloudKind.GOOGLE.label}: sign-in cancelled." }
    }

    private fun finishGoogle(r: AuthorizationResult) = scope.launch {
        message.value = runCatching {
            // Drive's emailAddress is also the device account name, which [googleAuth] needs to fetch fresh tokens silently.
            val (uid, email) = provider(CloudKind.GOOGLE).profile(r.accessToken ?: throw CloudException("No access token"))
            val acc = CloudAccount("google:$uid", CloudKind.GOOGLE, email)
            saveAccounts(_accounts.value.filter { it.id != acc.id } + acc)
            "Connected ${CloudKind.GOOGLE.label}: $email"
        }.getOrElse { "${CloudKind.GOOGLE.label}: ${it.message}" }
    }

    fun disconnect(acc: CloudAccount) {
        p.edit().remove("tok:${acc.id}").apply()
        if (autoUploadId == acc.id) autoUploadId = null
        saveAccounts(_accounts.value.filter { it.id != acc.id })
    }

    internal fun saveTokens(id: String, access: String, refresh: String, expiresIn: Long) {
        val old = runCatching { JSONObject(p.getString("tok:$id", "")!!) }.getOrNull()
        p.edit().putString("tok:$id", JSONObject().put("a", access).put("r", refresh.ifEmpty { old?.optString("r").orEmpty() })
            .put("e", System.currentTimeMillis() + expiresIn * 1000).toString()).apply()
    }

    /** Valid access token, refreshing when it expires within a minute. Blocking. */
    internal fun accessToken(acc: CloudAccount): String {
        if (acc.kind == CloudKind.GOOGLE) { // Play services caches and refreshes Google tokens itself
            val r = runCatching { Tasks.await(googleAuth(acc.name)) }.getOrElse { throw CloudException("Google Drive: ${it.cause?.message ?: it.message}") }
            return r.accessToken?.takeUnless { r.hasResolution() } ?: throw CloudException("Signed out, reconnect ${acc.kind.label}.")
        }
        val t = runCatching { JSONObject(p.getString("tok:${acc.id}", "")!!) }.getOrNull() ?: throw CloudException("Signed out, reconnect ${acc.kind.label}.")
        if (t.getLong("e") - 60_000 > System.currentTimeMillis()) return t.getString("a")
        val r = try { provider(acc.kind).refresh(t.getString("r")) }
            catch (e: CloudException) { throw CloudException("Session expired, disconnect and reconnect ${acc.kind.label}.") } // revoked / invalid_grant; IOExceptions pass through
        saveTokens(acc.id, r.getString("access_token"), r.optString("refresh_token"), r.optLong("expires_in", 3600))
        return r.getString("access_token")
    }

    /** Account used by "auto-upload results" (Pro). null = off. */
    var autoUploadId: String?
        get() = p.getString("auto", null)?.takeIf { id -> _accounts.value.any { it.id == id } }
        set(v) { p.edit().putString("auto", v).apply() }

    companion object {
        private const val B64 = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        @Volatile private var inst: CloudManager? = null
        fun get(ctx: Context): CloudManager = inst ?: synchronized(this) { inst ?: CloudManager(ctx).also { inst = it } }
    }
}
