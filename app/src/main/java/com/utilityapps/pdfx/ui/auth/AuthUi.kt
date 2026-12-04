package com.utilityapps.pdfx.ui.auth

import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.os.bundleOf
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.utilityapps.pdfx.R
import com.utilityapps.pdfx.ui.components.PdfxSheet
import com.utilityapps.pdfx.ui.components.PrimaryButton
import com.utilityapps.pdfx.ui.theme.PdfxTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL

/** Branded sign-in pill: logo on the left, label centred. */
@Composable
private fun SocialButton(text: String, @androidx.annotation.DrawableRes icon: Int, container: Color, content: Color, border: Color?, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(CircleShape).background(container)
            .then(if (border != null) Modifier.border(1.dp, border, CircleShape) else Modifier)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(icon), null, Modifier.align(Alignment.CenterStart).size(22.dp))
        Text(text, color = content, style = MaterialTheme.typography.titleMedium)
    }
}

/** Google button, Continue as guest. [onDone] fires after sign-in or guest choice. */
@Composable
fun SignInButtons(onDone: () -> Unit, modifier: Modifier = Modifier, onHero: Boolean = false) {
    val fg = if (onHero) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.Unspecified
    val ctx = LocalContext.current
    val activity = LocalActivity.current
    val store = remember { AuthStore.get(ctx) }
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }

    fun done(p: Profile) { store.signIn(p); onDone() }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SocialButton(stringResource(R.string.au_google), R.drawable.ic_google, Color.White, Color(0xFF1F1F1F), Color(0xFFDADCE0)) {
            error = null
            if (!AuthConfig.googleConfigured) { error = ctx.getString(R.string.au_not_configured, "Google"); return@SocialButton }
            val act = activity ?: return@SocialButton
            scope.launch {
                runCatching {
                    val req = GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(AuthConfig.GOOGLE_WEB_CLIENT_ID).build()).build()
                    val c = CredentialManager.create(act).getCredential(act, req).credential
                    require(c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) { "Unexpected credential" }
                    GoogleIdTokenCredential.createFrom(c.data).let { Profile("google", it.displayName ?: it.id, it.id, it.profilePictureUri?.toString()) }
                }.onSuccess(::done).onFailure { if (it !is androidx.credentials.exceptions.GetCredentialCancellationException) error = ctx.getString(R.string.au_failed, it.message) }
            }
        }
TextButton({ store.markPrompted(); onDone() }, Modifier.fillMaxWidth().heightIn(min = 48.dp), colors = if (onHero) ButtonDefaults.textButtonColors(contentColor = fg) else ButtonDefaults.textButtonColors()) { Text(stringResource(R.string.au_guest)) }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
    }
}

/** Offered once after onboarding (skippable via guest). */
@Composable
fun SignInScreen(onDone: () -> Unit) {
    Column(Modifier.fillMaxSize().background(PdfxTheme.colors.hero).systemBarsPadding().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(72.dp))
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.au_title), style = MaterialTheme.typography.headlineMedium, color = androidx.compose.ui.graphics.Color.White)
        Text(stringResource(R.string.au_sub), Modifier.padding(vertical = 12.dp), color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center)
        SignInButtons(onDone, onHero = true)
    }
}

@Composable
private fun Avatar(p: Profile?, size: androidx.compose.ui.unit.Dp = 44.dp) {
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, p?.photoUrl) {
        value = p?.photoUrl?.let { u -> withContext(Dispatchers.IO) { runCatching { URL(u).openStream().use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull() } }
    }
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
        val b = bmp
        if (b != null) Image(b, stringResource(R.string.au_cd_avatar), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (p != null && p.name.isNotBlank()) Text(p.name.first().uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.titleMedium)
        else Icon(painterResource(R.drawable.ic_user), null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** Settings row: avatar, name, email (or "Sign in"). */
@Composable
fun ProfileRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val p = remember { AuthStore.get(ctx) }.state.collectAsState().value.profile
    Row(modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        .clickable(onClick = onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(p)
        Column(Modifier.weight(1f)) {
            Text(p?.name?.ifBlank { null } ?: stringResource(if (p == null) R.string.au_tap_sign_in else R.string.au_guest_name), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(p?.email?.ifBlank { null } ?: stringResource(R.string.au_signed_out), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(painterResource(R.drawable.ic_fs_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Signed in: profile + Sign out. Signed out: the sign-in buttons. */
@Composable
fun AccountSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { AuthStore.get(ctx) }
    val p = store.state.collectAsState().value.profile
    val scope = rememberCoroutineScope()
    PdfxSheet(onDismiss, stringResource(R.string.au_title)) {
        if (p == null) SignInButtons(onDismiss) else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(p, 56.dp)
                Column {
                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                    Text(p.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.au_signed_in_as, p.provider.replaceFirstChar { it.uppercase() }), style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(8.dp))
            PrimaryButton(stringResource(R.string.au_sign_out), {
                scope.launch {
                    runCatching { CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest()) }
                    store.signOut(); onDismiss()
                }
            }, danger = true)
        }
    }
}
