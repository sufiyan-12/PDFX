package com.utilityapps.pdfx.ui.pro

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

enum class PlanKind { MONTHLY, YEARLY, LIFETIME }
class ProPlan(val kind: PlanKind, val price: String, val micros: Long, val details: ProductDetails, val offerToken: String?, val currency: String = "")

/** [feature] is "" when the dialog was opened from Settings/Home (no tool, so no "watch an ad" option). */
class ProRequest(val feature: String, val action: () -> Unit)

/**
 * Pro entitlement + Play Billing. Singleton; App calls [init] once. [isPro] reads Compose state.
 * Entitlement is cached in SharedPreferences (same pattern as SettingsStore) so Pro works offline; a successful full Play query is authoritative.
 */
object ProStore : PurchasesUpdatedListener {
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var client: BillingClient

    private var owned by mutableStateOf(false)
    private var fake by mutableStateOf(false)
    /** Reviewer unlock (Google Play review needs a way into paid features); separate from [owned] because a Play query overwrites that. */
    private var review by mutableStateOf(false)
    private val debuggable get() = ::app.isInitialized && app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    /** True when Play says so, or (debug builds only) the Settings toggle is on. */
    val isPro: Boolean get() = owned || review || (fake && debuggable)
    val showDebugToggle: Boolean get() = debuggable
    val debugFake: Boolean get() = fake

    var plans by mutableStateOf(emptyList<ProPlan>()); private set
    var pending by mutableStateOf(false); private set
    /** True if Play Billing cannot connect (no Play services, emulator without Play). */
    var unavailable by mutableStateOf(false); private set

    /** Non-null while the Pro dialog is open. */
    var request by mutableStateOf<ProRequest?>(null); private set

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        prefs = app.getSharedPreferences("pdfx_pro", Context.MODE_PRIVATE)
        owned = prefs.getBoolean("owned", false); fake = prefs.getBoolean("fake", false); review = prefs.getBoolean("review", false)
        client = BillingClient.newBuilder(app).setListener(this)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection().build()
        refresh()
    }

    /** True and unlocks Pro on this device when [code] matches [ProConfig.REVIEW_CODE_SHA256]. */
    fun redeemReviewCode(code: String): Boolean {
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(code.trim().uppercase().toByteArray()).joinToString("") { "%02x".format(it) }
        val ok = hash == ProConfig.REVIEW_CODE_SHA256
        if (ok) { review = true; prefs.edit().putBoolean("review", true).apply() }
        return ok
    }

    fun setDebugFake(on: Boolean) { fake = on; prefs.edit().putBoolean("fake", on).apply() }

    // ---- gate ---------------------------------------------------------------------------------------------------
    /** feature -> expiry (elapsedRealtime) of a rewarded-ad pass. In memory only: a restart ends passes early, never extends them. */
    private val passes = HashMap<String, Long>()
    fun grantPass(feature: String) { passes[feature] = android.os.SystemClock.elapsedRealtime() + ProConfig.REWARD_PASS_MS }
    private fun hasPass(feature: String) = (passes[feature] ?: 0L) > android.os.SystemClock.elapsedRealtime()

    /** Runs [action] now if Pro or a rewarded pass for [feature] is live; otherwise opens the Pro dialog (which can grant a pass after a rewarded ad). */
    fun require(feature: String, action: () -> Unit) {
        if (isPro || hasPass(feature)) action() else request = ProRequest(feature, action)
    }
    fun showDialog() { request = ProRequest("", {}) }
    fun dismiss() { request = null }

    // ---- billing ------------------------------------------------------------------------------------------------
    /** Connects if needed, then re-reads purchases and prices. [done] gets whether Pro is owned (after the purchase query). */
    fun refresh(done: (Boolean) -> Unit = {}) {
        if (client.isReady) { query(done); return }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(r: BillingResult) {
                if (r.responseCode == BillingClient.BillingResponseCode.OK) { unavailable = false; query(done) } else { unavailable = true; done(isPro) }
            }
            override fun onBillingServiceDisconnected() {}
        })
    }

    private fun query(done: (Boolean) -> Unit) {
        var all = emptyList<Purchase>(); var ok = true; var left = 2
        fun part(r: BillingResult, p: List<Purchase>) {
            val last = synchronized(this) { ok = ok && r.responseCode == BillingClient.BillingResponseCode.OK; all = all + p; --left == 0 }
            if (last) { if (ok) handle(all, authoritative = true); done(isPro) }
        }
        for (type in listOf(BillingClient.ProductType.SUBS, BillingClient.ProductType.INAPP))
            client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(type).build(), ::part)
        loadPlans()
    }

    private fun loadPlans() {
        fun prod(id: String, type: String) = QueryProductDetailsParams.Product.newBuilder().setProductId(id).setProductType(type).build()
        val got = mutableListOf<ProPlan>(); var left = 2
        // Both queries answered with nothing (no Play account, products not live): say so instead of "Loading" forever.
        fun publish() = synchronized(got) { plans = got.sortedBy { it.kind.ordinal }; if (--left == 0 && got.isEmpty()) unavailable = true }
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(prod(ProConfig.SUB_PRODUCT_ID, BillingClient.ProductType.SUBS))).build()) { r, res ->
            if (r.responseCode == BillingClient.BillingResponseCode.OK) res.productDetailsList.firstOrNull()?.let { d ->
                d.subscriptionOfferDetails.orEmpty().filter { it.offerId == null }.forEach { o -> // base plans only; promo offers are skipped
                    val kind = when (o.basePlanId) { ProConfig.BASE_PLAN_MONTHLY -> PlanKind.MONTHLY; ProConfig.BASE_PLAN_YEARLY -> PlanKind.YEARLY; else -> null }
                    val ph = o.pricingPhases.pricingPhaseList.lastOrNull()
                    if (kind != null && ph != null) synchronized(got) { got += ProPlan(kind, ph.formattedPrice, ph.priceAmountMicros, d, o.offerToken, ph.priceCurrencyCode) }
                }
            }
            publish()
        }
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(prod(ProConfig.LIFETIME_PRODUCT_ID, BillingClient.ProductType.INAPP))).build()) { r, res ->
            if (r.responseCode == BillingClient.BillingResponseCode.OK) res.productDetailsList.firstOrNull()?.let { d ->
                d.oneTimePurchaseOfferDetails?.let { o -> synchronized(got) { got += ProPlan(PlanKind.LIFETIME, o.formattedPrice, o.priceAmountMicros, d, null) } }
            }
            publish()
        }
    }

    fun buy(activity: Activity, plan: ProPlan) {
        val p = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(plan.details).apply { plan.offerToken?.let(::setOfferToken) }.build()
        client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(p)).build())
    }

    override fun onPurchasesUpdated(r: BillingResult, purchases: MutableList<Purchase>?) {
        if (r.responseCode == BillingClient.BillingResponseCode.OK) handle(purchases.orEmpty(), authoritative = false)
    }

    private fun handle(purchases: List<Purchase>, authoritative: Boolean) {
        val mine = purchases.filter { p -> p.products.any { it == ProConfig.SUB_PRODUCT_ID || it == ProConfig.LIFETIME_PRODUCT_ID } }
        val has = mine.any { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        pending = mine.any { it.purchaseState == Purchase.PurchaseState.PENDING }
        if (has || authoritative) { owned = has; prefs.edit().putBoolean("owned", has).apply() } // only a full query may revoke (refund/expiry)
        mine.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && !it.isAcknowledged }.forEach {
            client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(it.purchaseToken).build()) {} // unacknowledged = refunded after 3 days
        }
        if (has) request = null
    }
}

/** Gate helper: `requirePro("Redact") { openTool() }`. Opens the Pro dialog unless the user is Pro. */
fun requirePro(feature: String, action: () -> Unit) = ProStore.require(feature, action)
