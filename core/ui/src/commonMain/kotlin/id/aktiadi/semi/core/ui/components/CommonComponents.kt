package id.aktiadi.semi.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.ui.theme.SemiThemeTokens

@Composable
fun MoneyText(
    money: Money,
    modifier: Modifier = Modifier,
) {
    Text(
        text = money.format(),
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier,
    )
}

@Composable
fun ExpiryBadge(
    label: String,
    status: FreshnessStatus,
    modifier: Modifier = Modifier,
) {
    val semantics = SemiThemeTokens.semantics
    val color = when (status) {
        FreshnessStatus.SAFE -> semantics.freshGreen
        FreshnessStatus.EAT_TODAY -> semantics.warnAmber
        FreshnessStatus.PAST_SAFE_WINDOW -> semantics.dangerRed
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
fun EmptyStateView(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
) {
    val danger = SemiThemeTokens.semantics.dangerRed
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(danger.copy(alpha = 0.12f))
            .padding(12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = danger,
        )
    }
}
