package id.aktiadi.semi.feature.household

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

@Composable
fun FtueChecklistCard(
    hasStockedKitchen: Boolean,
    hasSavedRecipe: Boolean,
    hasCookedOrLeftovers: Boolean,
    hasMultipleMembers: Boolean,
    isCollapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    onDismiss: () -> Unit,
    onOpenFridge: () -> Unit,
    onOpenRecipes: () -> Unit,
    onOpenManageHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val steps = listOf(
        ChecklistStep("Stock your kitchen", hasStockedKitchen, "Add stock", onOpenFridge),
        ChecklistStep("Save your first recipe", hasSavedRecipe, "Add recipe", onOpenRecipes),
        ChecklistStep("Cook & save leftovers", hasCookedOrLeftovers, "Cook", onOpenRecipes),
        ChecklistStep("Invite your partner (optional)", hasMultipleMembers, "Invite", onOpenManageHome),
    )
    val completedCount = steps.count { it.done }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleCollapsed),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Getting Started", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "$completedCount of ${steps.size} done",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) {
                        Text("Dismiss")
                    }
                    IconButton(onClick = onToggleCollapsed) {
                        Icon(
                            imageVector = if (isCollapsed) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                            contentDescription = if (isCollapsed) "Expand checklist" else "Collapse checklist",
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { completedCount.toFloat() / steps.size.toFloat() },
                modifier = Modifier.fillMaxWidth(),
            )

            if (!isCollapsed) {
                steps.forEach { step ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (step.done) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            )
                            Text(
                                text = step.label,
                                style = MaterialTheme.typography.bodyMedium,
                                textDecoration = if (step.done) TextDecoration.LineThrough else TextDecoration.None,
                                color = if (step.done) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                        if (!step.done) {
                            TextButton(onClick = step.onClick) {
                                Text(step.actionLabel)
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class ChecklistStep(
    val label: String,
    val done: Boolean,
    val actionLabel: String,
    val onClick: () -> Unit,
)
