package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.UserProfile
import com.example.ui.AfterglowSection
import com.example.ui.screens.APP_VERSION
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalZenixSpacing
import com.example.ui.theme.LocalZenixTokens
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonPink
import kotlinx.coroutines.delay

private data class PopupMenuItemSpec(
    val section: AfterglowSection,
    val label: String,
    val icon: ImageVector
)

@Composable
fun SettingsPopupMenu(
    profile: UserProfile,
    userEmail: String?,
    currentSection: AfterglowSection,
    isRootSection: Boolean,
    showUpdateBadge: Boolean,
    onSelectSection: (AfterglowSection) -> Unit,
    onDismiss: () -> Unit,
    onRequestSignOut: () -> Unit
) {
    val tokens = LocalZenixTokens.current
    val spacing = LocalZenixSpacing.current

    val menuItems = remember {
        listOf(
            PopupMenuItemSpec(AfterglowSection.WATCHLIST, "Watchlist", Icons.Outlined.BookmarkBorder),
            PopupMenuItemSpec(AfterglowSection.RANKINGS, "Favourites and rankings", Icons.Outlined.EmojiEvents),
            PopupMenuItemSpec(AfterglowSection.STATISTICS, "Statistics", Icons.Outlined.BarChart),
            PopupMenuItemSpec(AfterglowSection.SMART_HUB, "Smart discovery", Icons.Outlined.Casino),
            PopupMenuItemSpec(AfterglowSection.UPDATES, "Updates", Icons.Outlined.Download),
            PopupMenuItemSpec(AfterglowSection.SETTINGS, "Settings and data", Icons.Outlined.Settings)
        )
    }

    // 6 nav items + Sign out button = 7 focusable targets
    val focusRequesters = remember { List(7) { FocusRequester() } }
    var focusedIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        delay(16L)
        runCatching { focusRequesters[0].requestFocus() }
    }

    val popupBg = tokens.dialogBackground
    val popupBorder = when (tokens.mode) {
        AppThemeMode.NEON_GLOSSY -> Color.White.copy(alpha = 0.20f)
        else -> tokens.outline
    }
    val popupShape = RoundedCornerShape(16.dp)
    val initialChar = profile.displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "Z"

    Column(
        modifier = Modifier
            .width(248.dp)
            .semantics { contentDescription = "Settings and navigation menu" }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.Escape -> {
                        onDismiss()
                        true
                    }
                    Key.DirectionDown -> {
                        val next = (focusedIndex + 1) % focusRequesters.size
                        focusedIndex = next
                        runCatching { focusRequesters[next].requestFocus() }
                        true
                    }
                    Key.DirectionUp -> {
                        val prev = (focusedIndex - 1 + focusRequesters.size) % focusRequesters.size
                        focusedIndex = prev
                        runCatching { focusRequesters[prev].requestFocus() }
                        true
                    }
                    else -> false
                }
            }
            .testTag("settings_popup_menu"),
        horizontalAlignment = Alignment.End
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
        ) {
            val tipX = size.width - 22.dp.toPx()
            val halfW = 6.dp.toPx()
            val bottomY = size.height + 0.5.dp.toPx()
            val fillPath = Path().apply {
                moveTo(tipX, 0f)
                lineTo(tipX + halfW, bottomY)
                lineTo(tipX - halfW, bottomY)
                close()
            }
            drawPath(path = fillPath, color = popupBg)
            val strokePath = Path().apply {
                moveTo(tipX - halfW, size.height)
                lineTo(tipX, 0f)
                lineTo(tipX + halfW, size.height)
            }
            drawPath(
                path = strokePath,
                color = popupBorder,
                style = Stroke(width = 0.75.dp.toPx())
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (tokens.useGlow) {
                        Modifier.neonGlow(tokens.primaryAccent, cornerRadius = 16.dp, alpha = 0.24f, spread = 8.dp)
                    } else Modifier
                )
                .clip(popupShape)
                .background(popupBg)
                .border(0.5.dp, popupBorder, popupShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(vertical = spacing.space2)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.space3, vertical = spacing.space2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.space3)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(tokens.primaryAccent.copy(alpha = 0.22f))
                        .border(1.dp, tokens.primaryAccent.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initialChar,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = tokens.primaryAccent
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!userEmail.isNullOrBlank()) {
                        Text(
                            text = userEmail,
                            style = MaterialTheme.typography.labelSmall,
                            color = NeonCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(
                color = tokens.outlineSubtle,
                modifier = Modifier.padding(vertical = spacing.space1)
            )

            menuItems.forEachIndexed { index, spec ->
                val isSelected = isRootSection && currentSection == spec.section
                val isUpdatesRow = spec.section == AfterglowSection.UPDATES
                val rowShape = RoundedCornerShape(10.dp)
                val rowBg = if (isSelected) tokens.primaryAccent.copy(alpha = 0.16f) else Color.Transparent
                val itemColor = if (isSelected) tokens.primaryAccent else tokens.textPrimary
                val iconColor = if (isSelected) tokens.primaryAccent else tokens.textSecondary
                val interaction = remember { MutableInteractionSource() }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.space2)
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(rowShape)
                        .background(rowBg)
                        .focusRequester(focusRequesters[index])
                        .onFocusChanged { if (it.isFocused) focusedIndex = index }
                        .zenixFocusRing(tokens.primaryAccent, 10.dp)
                        .clickable(
                            interactionSource = interaction,
                            indication = ripple(color = tokens.primaryAccent),
                            role = Role.Button,
                            onClick = { onSelectSection(spec.section) }
                        )
                        .padding(horizontal = spacing.space2, vertical = 10.dp)
                        .testTag("menu_${spec.section.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.space3)
                ) {
                    Icon(
                        imageVector = spec.icon,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = spec.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = itemColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (isUpdatesRow && showUpdateBadge) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(NeonPink.copy(alpha = 0.20f))
                                .border(0.5.dp, NeonPink.copy(alpha = 0.85f), RoundedCornerShape(50))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "NEW",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = NeonPink
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                color = tokens.outlineSubtle,
                modifier = Modifier.padding(vertical = spacing.space1)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.space3),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "v$APP_VERSION",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = tokens.textSecondary
                )
                val signOutInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .focusRequester(focusRequesters[6])
                        .onFocusChanged { if (it.isFocused) focusedIndex = 6 }
                        .zenixFocusRing(NeonPink, 10.dp)
                        .clickable(
                            interactionSource = signOutInteraction,
                            indication = ripple(color = NeonPink),
                            role = Role.Button,
                            onClick = onRequestSignOut
                        )
                        .padding(horizontal = spacing.space2, vertical = 8.dp)
                        .testTag("menu_sign_out_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = null,
                        tint = NeonPink,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Sign out",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = NeonPink
                    )
                }
            }
        }
    }
}
