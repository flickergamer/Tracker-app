package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ExploreDate
import com.example.data.model.MAX_RELEASE_REMINDERS
import com.example.data.model.ReleaseReminder
import com.example.data.model.ReleaseReminderLogic
import com.example.ui.theme.LocalZenixRadii
import com.example.ui.theme.LocalZenixSpacing
import com.example.ui.theme.LocalZenixTokens
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonPink
import java.util.Calendar

fun todayExploreDate(): ExploreDate {
    val cal = Calendar.getInstance()
    return ExploreDate(
        year = cal.get(Calendar.YEAR),
        month = cal.get(Calendar.MONTH) + 1,
        day = cal.get(Calendar.DAY_OF_MONTH)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersManagerBottomSheet(
    reminders: List<ReleaseReminder>,
    onRemoveReminder: (ReleaseReminder) -> Unit,
    onDismiss: () -> Unit,
    onSelectReminder: ((ReleaseReminder) -> Unit)? = null
) {
    val tokens = LocalZenixTokens.current
    val spacing = LocalZenixSpacing.current
    val radii = LocalZenixRadii.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sorted = remember(reminders) { ReleaseReminderLogic.sortBySoonest(reminders) }
    val today = remember { todayExploreDate() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tokens.dialogBackground,
        contentColor = tokens.textPrimary,
        shape = RoundedCornerShape(topStart = radii.lg, topEnd = radii.lg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = spacing.space4, vertical = spacing.space2),
            verticalArrangement = Arrangement.spacedBy(spacing.space3)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.space2)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = NeonAmber
                    )
                    Text(
                        text = "Release Reminders",
                        style = MaterialTheme.typography.titleLarge,
                        color = tokens.textPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(NeonAmber.copy(alpha = 0.16f))
                        .border(1.dp, NeonAmber.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .padding(horizontal = spacing.space3, vertical = 4.dp)
                ) {
                    Text(
                        text = "${sorted.size} / $MAX_RELEASE_REMINDERS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = NeonAmber
                    )
                }
            }

            if (sorted.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.space6),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.space2)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsNone,
                        contentDescription = null,
                        tint = tokens.textSecondary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = "No active reminders",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary
                    )
                    Text(
                        text = "Tap the bell icon on any Upcoming release in Explore to get notified a day before and on release day.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .testTag("reminders_manager_list"),
                    verticalArrangement = Arrangement.spacedBy(spacing.space2)
                ) {
                    items(sorted, key = { "${it.mediaType}_${it.tmdbId}" }) { reminder ->
                        val countdown = ReleaseReminderLogic.formatCountdown(reminder.releaseDate, today)
                        val accent = if (reminder.mediaType == "movie") NeonCyan else NeonPink
                        ReminderRowCard(
                            reminder = reminder,
                            countdownLabel = countdown,
                            accentColor = accent,
                            onRemove = { onRemoveReminder(reminder) },
                            onClick = onSelectReminder?.let { cb -> { cb(reminder) } }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.size(spacing.space2))
        }
    }
}

@Composable
fun ReminderRowCard(
    reminder: ReleaseReminder,
    countdownLabel: String,
    accentColor: Color,
    onRemove: () -> Unit,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalZenixTokens.current
    val spacing = LocalZenixSpacing.current
    val radii = LocalZenixRadii.current

    NeonGlassCard(
        modifier = modifier.fillMaxWidth(),
        accentColor = accentColor,
        cornerRadius = radii.md,
        glowAlpha = 0.14f,
        onClick = onClick,
        contentPadding = PaddingValues(
            start = spacing.space3,
            end = spacing.space1,
            top = spacing.space2,
            bottom = spacing.space2
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.space3)
        ) {
            Icon(
                imageVector = if (reminder.mediaType == "movie") Icons.Rounded.Movie else Icons.Rounded.Tv,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(20.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = reminder.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.space2),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (reminder.mediaType == "movie") "Movie" else "Series",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary
                    )
                    Text(
                        text = countdownLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (countdownLabel == "Today" || countdownLabel == "Tomorrow") NeonAmber else accentColor
                    )
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.testTag("remove_reminder_${reminder.mediaType}_${reminder.tmdbId}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove reminder for ${reminder.title}",
                    tint = tokens.textSecondary
                )
            }
        }
    }
}
