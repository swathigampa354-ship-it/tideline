package app.tideline.cleaner.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.tideline.cleaner.R
import app.tideline.cleaner.ui.components.TidelineTopBar

private data class Section(val heading: String, val body: String)

@Composable
private fun LegalPage(title: String, subtitle: String, sections: List<Section>, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TidelineTopBar(title = title, subtitle = subtitle, onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            sections.forEach { section ->
                Text(section.heading, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    section.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(18.dp))
                HorizontalDivider()
                Spacer(Modifier.height(18.dp))
            }
            Text(
                "Placeholder document — replace with your reviewed policy before publishing.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    LegalPage(
        title = LocalContext.current.getString(R.string.privacy_title),
        subtitle = "Last updated: preview build",
        onBack = onBack,
        sections = listOf(
            Section(
                "The short version",
                "Tideline works on your device. Your photos, videos, file names and thumbnails are " +
                    "never uploaded, and there is no account.",
            ),
            Section(
                "What Tideline reads",
                "With your permission, Tideline reads your photo and video library through Android's " +
                    "MediaStore so it can show items to you, compute local fingerprints (hashes) for " +
                    "duplicate detection, and measure sharpness or brightness. These calculations " +
                    "happen on the device and are stored in Tideline's local database.",
            ),
            Section(
                "Deletion",
                "Tideline never deletes anything on its own. You review every item, and Android shows " +
                    "its own confirmation before files are removed. On Android 11+ removed files usually " +
                    "go to Trash / Recently deleted where you can restore them.",
            ),
            Section(
                "Secret Space",
                "Files you move into Secret Space are encrypted with AES-256-GCM using a key derived " +
                    "from your passcode (PBKDF2). The key exists only in memory while the vault is " +
                    "unlocked. There is no recovery path if the passcode is lost.",
            ),
            Section(
                "Analytics and ads",
                "Analytics are off unless you opt in, and Tideline does not include advertising SDKs " +
                    "on paid plans. The free plan may show a promotional card inside the app; never " +
                    "during a deletion confirmation.",
            ),
            Section(
                "Your control",
                "Settings → Delete my data erases Tideline's decisions, history, fingerprints and vault " +
                    "from this device. Uninstalling the app removes everything Tideline stored.",
            ),
            Section(
                "Contact",
                "Questions: support@tideline.app",
            ),
        ),
    )
}

@Composable
fun TermsScreen(onBack: () -> Unit) {
    LegalPage(
        title = LocalContext.current.getString(R.string.terms_title),
        subtitle = "Preview build",
        onBack = onBack,
        sections = listOf(
            Section(
                "Using Tideline",
                "Tideline helps you review and delete media you own. You are responsible for the files " +
                    "you choose to delete and for keeping backups of anything irreplaceable.",
            ),
            Section(
                "Subscriptions",
                "Premium plans are billed by Google Play. Subscriptions renew automatically unless " +
                    "cancelled at least 24 hours before the period ends. Manage or cancel in Google Play " +
                    "→ Payments & subscriptions. Lifetime purchases are one-time and non-recurring.",
            ),
            Section(
                "Refunds",
                "Refunds follow Google Play's refund policy. Tideline cannot issue refunds directly.",
            ),
            Section(
                "Acceptable use",
                "Do not use Tideline to process media you do not have the right to modify.",
            ),
            Section(
                "Warranty and liability",
                "Tideline is provided as-is. To the extent permitted by law, the developer is not liable " +
                    "for data loss. All deletion happens on your explicit confirmation.",
            ),
            Section(
                "Privacy",
                "See the Privacy screen for how data is handled: locally, with no uploads.",
            ),
        ),
    )
}

@Composable
fun HelpScreen(onBack: () -> Unit) {
    LegalPage(
        title = LocalContext.current.getString(R.string.help_title),
        subtitle = "Answers to the usual questions",
        onBack = onBack,
        sections = listOf(
            Section("How does swiping work?", "Swipe right to keep an item, swipe left to mark it for deletion. Tap the card to undo your last decision. Every decision is saved immediately, so you can stop at any time."),
            Section("Is anything deleted straight away?", "No. Marked items wait in the review screen. When you tap delete there, Android shows its own confirmation dialog, and only then are files removed."),
            Section("Can I restore deleted photos?", "On Android 11 and newer, deleted files usually go to Trash / Recently deleted in your gallery app for about 30 days. Open Google Photos or Files to restore them."),
            Section("Why can't Tideline see my cloud photos?", "Tideline only works with media stored on this device, which is what Android allows. Cloud-only items are not visible or deletable through MediaStore."),
            Section("How does duplicate detection work?", "Tideline computes a SHA-256 hash of file contents for exact copies, and a 64-bit perceptual hash (dHash) for look-alikes. The best-resolution copy in each group is protected by default."),
            Section("What is 'recoverable' storage?", "An estimate based on your library size. Exact figures are only reported after Android confirms the files are gone."),
            Section("Does Tideline upload anything?", "No. There is no cloud, no account and no media upload. Fingerprints and decisions stay in a local database."),
            Section("I forgot my Secret Space passcode", "There is no reset. The vault key is derived from your passcode and never stored, so encrypted files cannot be recovered without it."),
            Section("Reminders aren't arriving", "Check that notifications are allowed for Tideline, then confirm a reminder time in Settings. Reminders are scheduled locally by WorkManager."),
            Section("How do I cancel Premium?", "Open Google Play → Payments & subscriptions → Subscriptions → Tideline → Cancel. Your free tools keep working."),
        ),
    )
}
