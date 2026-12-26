package app.tideline.cleaner.ui.screens

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.tideline.cleaner.R
import app.tideline.cleaner.data.billing.BillingState
import app.tideline.cleaner.data.billing.PlanType
import app.tideline.cleaner.data.billing.PremiumPlan
import app.tideline.cleaner.ui.LocalAppGraph
import app.tideline.cleaner.ui.TidelineViewModelFactory
import app.tideline.cleaner.ui.components.LoadingState
import app.tideline.cleaner.ui.viewmodel.PaywallViewModel

private data class Feature(val label: String, val free: Boolean)

private val features = listOf(
    Feature("Swipe month by month", true),
    Feature("50 swipes a day", true),
    Feature("Screenshot & blurry detection", true),
    Feature("Basic storage overview", true),
    Feature("Unlimited swipes", false),
    Feature("Duplicate & similar photo scanning", false),
    Feature("Large file and video cleanup", false),
    Feature("Secret Space (encrypted vault)", false),
    Feature("On This Day memories", false),
    Feature("Widgets and full history", false),
    Feature("No ads, ever", false),
)

@Composable
fun PaywallScreen(onClose: () -> Unit, onManageSubscription: () -> Unit) {
    val graph = LocalAppGraph.current
    val context = LocalContext.current
    val vm: PaywallViewModel = viewModel(factory = TidelineViewModelFactory(graph))
    val state by vm.state.collectAsStateWithLifecycle()
    val activity = context as? Activity

    LaunchedEffect(state.purchaseSucceeded) {
        if (state.purchaseSucceeded) {
            kotlinx.coroutines.delay(900)
            onClose()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.restore() }) { Text(context.getString(R.string.paywall_restore)) }
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Text(context.getString(R.string.paywall_title), style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                context.getString(R.string.paywall_sub),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))

            val billing = state.billing
            when (billing) {
                BillingState.Initializing -> LoadingState("Connecting to Google Play…")
                BillingState.Unavailable -> Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        context.getString(R.string.paywall_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                is BillingState.Ready -> {
                    if (billing.isPremium) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    context.getString(R.string.paywall_premium_active),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    "Thanks for supporting Tideline. Manage or cancel any time in Google Play.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(onClick = onManageSubscription) {
                                    Text(context.getString(R.string.paywall_manage))
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    if (billing.plans.isEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "No plans are configured for this build yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    } else {
                        billing.plans.forEach { plan ->
                            PlanCard(
                                plan = plan,
                                selected = state.selectedPlan == plan.type,
                                onSelect = { vm.selectPlan(plan.type) },
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text("What's included", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            features.forEach { feature ->
                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (feature.free) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        feature.label,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (feature.free) "Free" else "Premium",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                context.getString(R.string.paywall_terms_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(28.dp))
        }

        Surface(tonalElevation = 3.dp) {
            Column(Modifier.padding(16.dp)) {
                state.message?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                Button(
                    onClick = { if (activity != null) vm.purchase(activity) },
                    enabled = state.billing is BillingState.Ready && !state.busy,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    if (state.busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(context.getString(R.string.paywall_continue))
                    }
                }
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text(context.getString(R.string.paywall_skip))
                }
            }
        }
    }
}

@Composable
private fun PlanCard(plan: PremiumPlan, selected: Boolean, onSelect: () -> Unit) {
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(if (selected) 2.dp else 1.dp, border, RoundedCornerShape(18.dp))
            .clickable(onClick = onSelect),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when (plan.type) {
                            PlanType.MONTHLY -> "Monthly"
                            PlanType.YEARLY -> "Yearly"
                            PlanType.LIFETIME -> "Lifetime"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (plan.type == PlanType.YEARLY) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                "Best value",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    if (plan.isSubscription) "Renews automatically · cancel anytime" else "One-time purchase",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                plan.priceText.ifBlank { "—" },
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}
