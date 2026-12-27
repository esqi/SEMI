package id.aktiadi.semi.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import id.aktiadi.semi.MainActivity
import id.aktiadi.semi.WidgetStockActions
import id.aktiadi.semi.core.model.StapleLevel
import id.aktiadi.semi.core.model.TrackingMode
import id.aktiadi.semi.core.model.WidgetStockItem
import id.aktiadi.semi.core.model.WidgetStockSelector
import id.aktiadi.semi.core.model.WidgetStockSnapshot
import id.aktiadi.semi.core.ui.platform.WidgetStockBridge

class QuickSubtractWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        WidgetStockBridge.init(context)
        provideContent {
            val snapshot by WidgetStockActions.observeSnapshot().collectAsState()
            GlanceTheme {
                WidgetContent(snapshot)
            }
        }
    }

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable,
    ) {
        WidgetStockActions.reportError(throwable, "glance_widget_composition")
        super.onCompositionError(context, glanceId, appWidgetId, throwable)
    }
}

@androidx.compose.runtime.Composable
private fun WidgetContent(snapshot: WidgetStockSnapshot?) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(16.dp)
            .padding(12.dp),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity<MainActivity>()),
            ) {
                Text(
                    text = "SEMI",
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Text(
                    text = snapshot?.householdName ?: "Quick Stock",
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant),
                    maxLines = 1,
                )
            }
            if (snapshot != null) {
                Button(
                    text = "↻",
                    onClick = actionRunCallback<QuickRefreshActionCallback>(),
                )
            }
        }

        Spacer(GlanceModifier.height(6.dp))

        if (snapshot == null) {
            EmptyStateCard(
                message = "Open SEMI to sign in and sync your fridge.",
                actionLabel = "Open SEMI",
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            )
            return@Column
        }

        val lastAction = snapshot.lastAction
        if (lastAction != null && snapshot.canEdit) {
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(GlanceTheme.colors.primaryContainer)
                    .cornerRadius(8.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = lastAction.summaryLabel,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(6.dp))
                Button(
                    text = "Undo",
                    onClick = actionRunCallback<QuickUndoActionCallback>(),
                )
            }
            Spacer(GlanceModifier.height(6.dp))
        }

        if (snapshot.items.isEmpty()) {
            EmptyStateCard(
                message = "Add or pin items in Fridge for one-tap updates.",
                actionLabel = "Open Fridge",
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            )
            return@Column
        }

        LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            items(snapshot.items, itemId = { WidgetStockSelector.stableWidgetItemId(it.ingredientId) }) { item ->
                WidgetItemRow(item = item, canEdit = snapshot.canEdit)
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun WidgetItemRow(item: WidgetStockItem, canEdit: Boolean) {
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Text(
                text = item.name,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            val detail = if (item.isExpiringSoon) "${item.formattedQty} • Expiring" else item.formattedQty
            Text(
                text = detail,
                style = TextStyle(
                    color = if (item.isExpiringSoon) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant,
                ),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.width(6.dp))
        if (canEdit) {
            when (item.trackingMode) {
                TrackingMode.EXACT -> {
                    if (item.cachedTotalQty > 1e-9) {
                        Button(
                            text = "−",
                            onClick = actionRunCallback<QuickSubtractActionCallback>(
                                actionParametersOf(IngredientIdParam to item.ingredientId),
                            ),
                        )
                    } else {
                        Text(
                            text = "Out",
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant),
                        )
                    }
                }
                TrackingMode.LEVEL -> {
                    if (item.stapleLevel != StapleLevel.OUT) {
                        Button(
                            text = item.stepLabel,
                            onClick = actionRunCallback<QuickSubtractActionCallback>(
                                actionParametersOf(IngredientIdParam to item.ingredientId),
                            ),
                        )
                    } else {
                        Text(
                            text = "Out",
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant),
                        )
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun EmptyStateCard(
    message: String,
    actionLabel: String,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier.padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant),
        )
        Spacer(GlanceModifier.height(8.dp))
        Button(
            text = actionLabel,
            onClick = actionStartActivity<MainActivity>(),
        )
    }
}
