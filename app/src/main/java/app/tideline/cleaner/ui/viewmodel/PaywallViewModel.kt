package app.tideline.cleaner.ui.viewmodel

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tideline.cleaner.core.AppGraph
import app.tideline.cleaner.data.billing.BillingEvent
import app.tideline.cleaner.data.billing.BillingState
import app.tideline.cleaner.data.billing.Entitlement
import app.tideline.cleaner.data.billing.PlanType
import app.tideline.cleaner.data.billing.PremiumPlan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PaywallUiState(
    val billing: BillingState = BillingState.Initializing,
    val entitlement: Entitlement? = null,
    val selectedPlan: PlanType = PlanType.YEARLY,
    val message: String? = null,
    val busy: Boolean = false,
    val purchaseSucceeded: Boolean = false,
)

class PaywallViewModel(private val graph: AppGraph) : ViewModel() {

    private val _state = MutableStateFlow(PaywallUiState())
    val state: StateFlow<PaywallUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            graph.billing.state.collect { billing ->
                _state.value = _state.value.copy(billing = billing)
            }
        }
        viewModelScope.launch {
            graph.entitlements.entitlement.collect { entitlement ->
                _state.value = _state.value.copy(entitlement = entitlement)
            }
        }
        viewModelScope.launch {
            graph.billing.events.collect { event ->
                _state.value = when (event) {
                    BillingEvent.PurchaseSucceeded -> _state.value.copy(
                        busy = false,
                        purchaseSucceeded = true,
                        message = "Premium unlocked. Thank you!",
                    )
                    BillingEvent.PurchaseCancelled -> _state.value.copy(
                        busy = false,
                        message = "Purchase cancelled — nothing was charged",
                    )
                    BillingEvent.PurchasePending -> _state.value.copy(
                        busy = false,
                        message = "Waiting for Google Play to confirm your purchase…",
                    )
                    is BillingEvent.PurchaseFailed -> _state.value.copy(busy = false, message = event.message)
                    BillingEvent.NothingToRestore -> _state.value.copy(
                        busy = false,
                        message = "No previous purchases found on this account",
                    )
                    is BillingEvent.Restored -> _state.value.copy(
                        busy = false,
                        message = if (event.premium) "Purchases restored" else "Nothing to restore",
                    )
                    is BillingEvent.Error -> _state.value.copy(busy = false, message = event.message)
                }
            }
        }
        graph.billing.start()
    }

    fun selectPlan(type: PlanType) {
        _state.value = _state.value.copy(selectedPlan = type)
    }

    fun plan(): PremiumPlan? {
        val ready = _state.value.billing as? BillingState.Ready ?: return null
        return ready.plans.firstOrNull { it.type == _state.value.selectedPlan }
            ?: ready.plans.firstOrNull()
    }

    fun purchase(activity: Activity) {
        val plan = plan()
        if (plan == null) {
            _state.value = _state.value.copy(message = "That plan isn't available on this device right now")
            return
        }
        val immediate = graph.billing.purchase(activity, plan)
        _state.value = _state.value.copy(
            busy = immediate == null,
            message = when (immediate) {
                null -> "Opening Google Play…"
                is BillingEvent.PurchaseFailed -> immediate.message
                BillingEvent.PurchaseCancelled -> "Purchase cancelled"
                else -> null
            },
        )
    }

    fun restore() {
        _state.value = _state.value.copy(busy = true)
        graph.billing.restore()
    }

    fun setDebugPremium(enabled: Boolean) {
        viewModelScope.launch { graph.entitlements.setDebugPremium(enabled) }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    override fun onCleared() {
        super.onCleared()
    }
}
