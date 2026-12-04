package com.utilityapps.pdfx.ui.auth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** [provider] is "google" or "facebook"; a guest is simply no profile with [AuthState.prompted] = true. */
data class Profile(val provider: String, val name: String, val email: String, val photoUrl: String?)
data class AuthState(val profile: Profile? = null, val prompted: Boolean = false)

// Same SharedPreferences + StateFlow pattern as SettingsStore; no backend, nothing leaves the device.
class AuthStore private constructor(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("pdfx_auth", Context.MODE_PRIVATE)
    private val _s = MutableStateFlow(read())
    val state: StateFlow<AuthState> get() = _s

    private fun read() = AuthState(
        p.getString("provider", null)?.let { Profile(it, p.getString("name", "").orEmpty(), p.getString("email", "").orEmpty(), p.getString("photo", null)) },
        p.getBoolean("prompted", false),
    )

    fun signIn(pr: Profile) = write(AuthState(pr, true))
    fun signOut() = write(AuthState(null, true))
    fun markPrompted() = write(_s.value.copy(prompted = true))

    private fun write(s: AuthState) {
        p.edit().putString("provider", s.profile?.provider).putString("name", s.profile?.name).putString("email", s.profile?.email)
            .putString("photo", s.profile?.photoUrl).putBoolean("prompted", s.prompted).apply()
        _s.value = s
    }

    companion object {
        @Volatile private var inst: AuthStore? = null
        fun get(ctx: Context): AuthStore = inst ?: synchronized(this) { inst ?: AuthStore(ctx.applicationContext).also { inst = it } }
    }
}
