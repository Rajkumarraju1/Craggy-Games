package com.rkdevstudios.craggygames.ui.settings

import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rkdevstudios.craggygames.ads.AdsController
import com.rkdevstudios.craggygames.data.GameRepository
import com.rkdevstudios.craggygames.data.LibraryStore
import com.rkdevstudios.craggygames.data.SettingsStore
import com.rkdevstudios.craggygames.ui.theme.Palette

/**
 * Settings screen (Home header gear).
 *
 * Matches the existing Craggy Games dark-neon design language: #0A0F1E
 * background, #111827 rounded group cards with the standard subtle border,
 * gradient icon tiles like the Categories cards. Plain surfaces only —
 * no new glow effects (single-glow rule). No account/profile/cloud surface
 * exists by design; every row maps to real functionality.
 */
@Composable
fun SettingsScreen(
    settingsStore: SettingsStore,
    libraryStore: LibraryStore,
    gameRepository: GameRepository,
    adsController: AdsController,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val keepScreenOn by settingsStore.keepScreenOn.collectAsStateWithLifecycle()

    // Destructive-action confirmations (null = no dialog open).
    var confirmAction by remember { mutableStateOf<ClearAction?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Palette.Background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader(onBack = onBack)

        SectionLabel("GAMEPLAY")
        SettingsGroup {
            ToggleRow(
                icon = Icons.Filled.SportsEsports,
                title = "Keep screen on while playing",
                subtitle = "The screen won't turn off during a game",
                checked = keepScreenOn,
                onCheckedChange = settingsStore::setKeepScreenOn,
            )
        }

        SectionLabel("PRIVACY")
        SettingsGroup {
            ActionRow(
                icon = Icons.Filled.VerifiedUser,
                title = "Privacy Choices",
                subtitle = "Manage your ad consent choices",
            ) {
                val activity = context as? Activity
                if (activity == null) {
                    Toast.makeText(context, "Ad privacy options unavailable", Toast.LENGTH_SHORT).show()
                    return@ActionRow
                }
                // UMP shows a form only when one is required for this
                // device/region; otherwise it completes silently by design.
                // Every outcome gets explicit user feedback — never silence.
                adsController.showPrivacyOptions(activity) { outcome ->
                    val message = when (outcome) {
                        AdsController.PrivacyOptionsOutcome.SHOWN -> null // the form is its own feedback
                        AdsController.PrivacyOptionsOutcome.NOT_REQUIRED ->
                            "No privacy options are needed in your region right now"
                        AdsController.PrivacyOptionsOutcome.FAILED ->
                            "Couldn't load privacy options. Check your connection and try again."
                        AdsController.PrivacyOptionsOutcome.DISABLED ->
                            "Ads are disabled in this build"
                    }
                    // The UMP callback may arrive off the main thread; toasts
                    // must be shown from a looper thread.
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        message?.let {
                            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            // Hidden until a real policy URL exists — never a placeholder link.
            if (PRIVACY_POLICY_URL.isNotBlank()) {
                ActionRow(
                    icon = Icons.Filled.Gavel,
                    title = "Privacy Policy",
                    subtitle = "Read the full policy in your browser",
                ) {
                    openUrl(context, PRIVACY_POLICY_URL)
                }
            }
        }

        SectionLabel("DATA")
        SettingsGroup {
            ActionRow(
                icon = Icons.Filled.Delete,
                iconAccent = Palette.AccentPink,
                title = "Clear recent games",
                subtitle = "Removes your Continue Playing history",
            ) { confirmAction = ClearAction.RECENTS }
            ActionRow(
                icon = Icons.Filled.Delete,
                iconAccent = Palette.AccentPink,
                title = "Clear favorites",
                subtitle = "Removes all hearted games",
            ) { confirmAction = ClearAction.FAVORITES }
            ActionRow(
                icon = Icons.Filled.Refresh,
                title = "Clear cached catalog",
                subtitle = "Games re-download on the next refresh",
            ) { confirmAction = ClearAction.CATALOG_CACHE }
        }

        SectionLabel("SUPPORT")
        SettingsGroup {
            ActionRow(
                icon = Icons.Filled.Email,
                title = "Contact & Support",
                subtitle = "Need help or have feedback? Tap here to contact Craggy Games support.",
            ) { contactSupport(context) }
        }

        SectionLabel("ABOUT")
        SettingsGroup {
            AboutRow(title = "Craggy Games", subtitle = "A game hub by RK Dev Studios")
            val version = remember { appVersion(context) }
            AboutRow(title = "Version", subtitle = version)
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    confirmAction?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            containerColor = Palette.Surface,
            titleContentColor = Palette.TextPrimary,
            textContentColor = Palette.TextSecondary,
            title = { Text(action.title) },
            text = { Text(action.message) },
            confirmButton = {
                TextButton(onClick = {
                    action.perform(libraryStore, gameRepository)
                    confirmAction = null
                    Toast.makeText(context, action.toast, Toast.LENGTH_SHORT).show()
                }) {
                    Text("Clear", color = Palette.AccentPink, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmAction = null }) {
                    Text("Cancel", color = Palette.TextSecondary)
                }
            },
        )
    }
}

/** Destructive actions behind confirmation dialogs. */
private enum class ClearAction(
    val title: String,
    val message: String,
    val toast: String,
) {
    RECENTS(
        "Clear recent games?",
        "Your Continue Playing history will be removed. This can't be undone.",
        "Recent games cleared",
    ),
    FAVORITES(
        "Clear favorites?",
        "All hearted games will be removed. This can't be undone.",
        "Favorites cleared",
    ),
    CATALOG_CACHE(
        "Clear cached catalog?",
        "The downloaded game catalog will be deleted. It re-downloads on the next refresh; until then the built-in game list is used.",
        "Catalog cache cleared",
    ),
    ;

    fun perform(libraryStore: LibraryStore, gameRepository: GameRepository) {
        when (this) {
            RECENTS -> libraryStore.clearRecentlyPlayed()
            FAVORITES -> libraryStore.clearFavorites()
            CATALOG_CACHE -> gameRepository.clearCatalogCache()
        }
    }
}

@Composable
private fun SettingsHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Back to games",
                tint = Palette.TextPrimary,
                modifier = Modifier.size(26.dp),
            )
        }
        Text(
            text = "Settings",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.5.sp,
        color = Palette.TextSecondary,
        modifier = Modifier.padding(start = 22.dp, top = 18.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .background(Palette.Surface, RoundedCornerShape(16.dp))
            .border(1.dp, Palette.TextSecondary.copy(alpha = 0.15f), RoundedCornerShape(16.dp)),
    ) {
        content()
    }
}

@Composable
private fun RowContent(
    icon: ImageVector,
    iconAccent: Color,
    title: String,
    subtitle: String?,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    Brush.linearGradient(listOf(iconAccent, iconAccent.copy(alpha = 0.55f))),
                    RoundedCornerShape(12.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Palette.TextPrimary,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = Palette.TextSecondary,
                )
            }
        }
        // Optional trailing control (e.g. the Gameplay Switch). The text
        // column above carries weight(1f), so this stays INSIDE the group
        // card instead of being pushed past its edge.
        if (trailing != null) {
            Spacer(modifier = Modifier.size(8.dp))
            trailing()
        }
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowContent(
            icon = icon,
            iconAccent = Palette.PrimaryBlue,
            title = title,
            subtitle = subtitle,
            trailing = {
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = Palette.PrimaryBlue,
                        checkedThumbColor = Color.White,
                        uncheckedTrackColor = Palette.ChipDark,
                        uncheckedThumbColor = Palette.TextSecondary,
                        uncheckedBorderColor = Palette.TextSecondary.copy(alpha = 0.4f),
                    ),
                )
            },
        )
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconAccent: Color = Palette.PrimaryBlue,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        RowContent(icon = icon, iconAccent = iconAccent, title = title, subtitle = subtitle)
    }
}

@Composable
private fun AboutRow(title: String, subtitle: String) {
    RowContent(icon = Icons.Filled.SportsEsports, iconAccent = Palette.PrimaryPurple, title = title, subtitle = subtitle)
}

/** Reads the live version name/code from the package manager. */
private fun appVersion(context: android.content.Context): String = try {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    "${info.versionName ?: "—"} (${info.longVersionCode})"
} catch (t: Throwable) {
    "—"
}

/** Official support address; also published in the privacy policy. */
private const val SUPPORT_EMAIL = "rkdevstudios.apps@gmail.com"

/**
 * Opens the user's default email app pre-addressed to support. ACTION_SENDTO
 * with a mailto: URI resolves to email apps only (no file/chooser noise);
 * failures (no email app installed) surface as a toast, never a crash.
 */
private fun contactSupport(context: android.content.Context) {
    val intent = android.content.Intent(android.content.Intent.ACTION_SENDTO).apply {
        data = android.net.Uri.parse(
            "mailto:$SUPPORT_EMAIL?subject=${android.net.Uri.encode("Craggy Games Support")}",
        )
    }
    try {
        context.startActivity(intent)
    } catch (t: Throwable) {
        Toast.makeText(context, "No email app available", Toast.LENGTH_SHORT).show()
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    try {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
    } catch (t: Throwable) {
        Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Official hosted policy URL on rkdevstudios.com.
 * Required by AdMob/Play before production ads. Blank = the Privacy Policy
 * row stays hidden.
 */
private const val PRIVACY_POLICY_URL =
    "https://rkdevstudios.com/legal/craggy-games/privacy"
