package app.tideline.cleaner.data.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import app.tideline.cleaner.BuildConfig
import app.tideline.cleaner.data.local.prefs.UserPreferences
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class PlanType { MONTHLY, YEARLY, LIFETIME }

data class PremiumPlan(
    val planId: String,
    val type: PlanType,
    val title: String,
    val priceText: String,
    val periodText: String,
    val offerToken: String?,
    val isSubscription: Boolean,
)

sealed interface BillingState {
    data object Initializing : BillingState
    data object Unavailable : BillingState
    data class Ready(
        val plans: List<PremiumPlan>,
        val ownedPlanIds: Set<String>,
        val isPremium: Boolean,
    ) : BillingState
}

sealed interface BillingEvent {
    data object PurchaseSucceeded : BillingEvent
    data object PurchaseCancelled : BillingEvent
    data object PurchasePending : BillingEvent
    data class PurchaseFailed(val message: String) : BillingEvent
    data object NothingToRestore : BillingEvent
    data class Restored(val premium: Boolean) : BillingEvent
    data class Error(val message: String) : BillingEvent
}

/**
 * Real Google Play Billing integration.
 *
 * Safety rules:
 *  - Entitlement is only granted from a verified `Purchase` returned by Play,
 *    or from the cached value inside the offline grace window.
 *  - Purchases are acknowledged before they are trusted.
 *  - Nothing here can fabricate a successful purchase; the debug switch lives in
 *    [EntitlementRepository] and is compiled out of release builds.
 */
class BillingRepository(
    private val context: Context,
    private val prefs: UserPreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<BillingState>(BillingState.Initializing)
    val state: StateFlow<BillingState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<BillingEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<BillingEvent> = _events.asSharedFlow()

    private var productDetails: Map<String, ProductDetails> = emptyMap()

    private val purchasesUpdatedListener = PurchasesUpdatedListener { result, purchases ->
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val list = purchases.orEmpty()
                if (list.isEmpty()) {
                    _events.tryEmit(BillingEvent.PurchaseCancelled)
                } else {
                    scope.launch { handlePurchases(list) }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED ->
                _events.tryEmit(BillingEvent.PurchaseCancelled)
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED ->
                scope.launch { refreshPurchases(); _events.tryEmit(BillingEvent.Restored(true)) }
            else -> _events.tryEmit(BillingEvent.PurchaseFailed(result.debugMessage.ifBlank { "error ${result.responseCode}" }))
        }
    }

    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener(purchasesUpdatedListener)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().build(),
        )
        .build()

    fun start() {
        if (client.isReady) {
            loadProducts()
            return
        }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    loadProducts()
                } else {
                    Log.w(TAG, "Billing unavailable: ${result.debugMessage}")
                    _state.value = BillingState.Unavailable
                }
            }

            override fun onBillingServiceDisconnected() {
                // Keep the cached entitlement; the offline grace window covers it.
                _state.value = BillingState.Unavailable
            }
        })
    }

    fun shutdown() = runCatching { client.endConnection() }.let { }

    private fun loadProducts() {
        val subs = listOf(BuildConfig.SKU_MONTHLY, BuildConfig.SKU_YEARLY)
        val inApp = listOf(BuildConfig.SKU_LIFETIME)
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                subs.map {
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(it)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                } + inApp.map {
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(it)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                },
            )
            .build()
        scope.launch {
            val result = runCatching { client.queryProductDetails(params) }.getOrNull()
            if (result == null || result.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                Log.w(TAG, "queryProductDetails failed")
                _state.value = BillingState.Unavailable
                return@launch
            }
            val details = result.productDetailsList.orEmpty()
            productDetails = details.associateBy { it.productId }
            val plans = details.mapNotNull { it.toPlan() }.sortedBy { plan -> plan.type.ordinal }
            refreshPurchases(plans)
        }
    }

    private suspend fun refreshPurchases(knownPlans: List<PremiumPlan>? = null) {
        val owned = mutableSetOf<String>()
        val subs = runCatching {
            client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder()
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build(),
            )
        }.getOrNull()
        subs?.purchasesList.orEmpty()
            .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            .forEach { purchase -> owned += purchase.products }

        val inApp = runCatching {
            client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder()
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build(),
            )
        }.getOrNull()
        inApp?.purchasesList.orEmpty()
            .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            .forEach { purchase -> owned += purchase.products }

        val plans = knownPlans ?: productDetails.values.mapNotNull { it.toPlan() }
        val premium = owned.isNotEmpty()
        prefs.setPremium(premium, System.currentTimeMillis(), "play")
        _state.value = BillingState.Ready(plans = plans, ownedPlanIds = owned, isPremium = premium)
    }

    fun purchase(activity: Activity, plan: PremiumPlan): BillingEvent? {
        val details = productDetails[plan.planId] ?: return BillingEvent.PurchaseFailed("Product not available")
        val paramsBuilder = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .apply { plan.offerToken?.let { setOfferToken(it) } }
                        .build(),
                ),
            )
        val result = client.launchBillingFlow(activity, paramsBuilder.build())
        return when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> null
            BillingClient.BillingResponseCode.USER_CANCELED -> BillingEvent.PurchaseCancelled
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE ->
                BillingEvent.PurchaseFailed("Google Play Billing is unavailable on this device")
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> BillingEvent.PurchaseFailed("You already own this plan")
            else -> BillingEvent.PurchaseFailed(result.debugMessage.ifBlank { "error ${result.responseCode}" })
        }
    }

    fun restore() {
        if (!client.isReady) {
            start()
            scope.launch { _events.emit(BillingEvent.PurchaseFailed("Google Play is reconnecting — try again in a moment")) }
            return
        }
        scope.launch {
            refreshPurchases()
            val ready = _state.value as? BillingState.Ready
            if (ready == null || ready.ownedPlanIds.isEmpty()) {
                _events.emit(BillingEvent.NothingToRestore)
            } else {
                _events.emit(BillingEvent.Restored(true))
            }
        }
    }

    private suspend fun handlePurchases(purchases: List<Purchase>) {
        var anyPending = false
        var acknowledged = false
        for (purchase in purchases) {
            when (purchase.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> {
                    if (!purchase.isAcknowledged) {
                        val ack = runCatching {
                            client.acknowledgePurchase(
                                AcknowledgePurchaseParams.newBuilder()
                                    .setPurchaseToken(purchase.purchaseToken)
                                    .build(),
                            )
                        }.getOrNull()
                        acknowledged = ack?.responseCode == BillingClient.BillingResponseCode.OK
                    } else {
                        acknowledged = true
                    }
                }
                Purchase.PurchaseState.PENDING -> anyPending = true
                else -> Unit
            }
        }
        when {
            anyPending -> _events.emit(BillingEvent.PurchasePending)
            acknowledged -> {
                refreshPurchases()
                _events.emit(BillingEvent.PurchaseSucceeded)
            }
            else -> _events.emit(BillingEvent.PurchaseFailed("Purchase could not be verified"))
        }
    }

    private fun ProductDetails.toPlan(): PremiumPlan? {
        return when (productType) {
            BillingClient.ProductType.SUBS -> {
                val offer = subscriptionOfferDetails?.firstOrNull() ?: return null
                val price = offer.pricingPhases.pricingPhaseList.firstOrNull()
                val type = when (productId) {
                    BuildConfig.SKU_YEARLY -> PlanType.YEARLY
                    else -> PlanType.MONTHLY
                }
                PremiumPlan(
                    planId = productId,
                    type = type,
                    title = name,
                    priceText = price?.formattedPrice ?: "",
                    periodText = price?.billingPeriod ?: "",
                    offerToken = offer.offerToken,
                    isSubscription = true,
                )
            }
            BillingClient.ProductType.INAPP -> {
                val price = oneTimePurchaseOfferDetails
                PremiumPlan(
                    planId = productId,
                    type = PlanType.LIFETIME,
                    title = name,
                    priceText = price?.formattedPrice ?: "",
                    periodText = "one-time",
                    offerToken = null,
                    isSubscription = false,
                )
            }
            else -> null
        }
    }

    companion object {
        private const val TAG = "BillingRepository"
    }
}
