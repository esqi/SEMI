package id.aktiadi.semi.core.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import id.aktiadi.semi.core.domain.AppResult
import id.aktiadi.semi.core.domain.PhotoStorage
import id.aktiadi.semi.core.model.FreshnessStatus
import id.aktiadi.semi.core.model.HouseholdId
import id.aktiadi.semi.core.model.Money
import id.aktiadi.semi.core.model.PhotoId
import id.aktiadi.semi.core.ui.platform.decodeImageBitmap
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

@Composable
fun PhotoAttachmentRow(
    label: String,
    hasPhoto: Boolean,
    isBusy: Boolean,
    canEdit: Boolean,
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit,
    onViewPhoto: (() -> Unit)? = null,
    onRemovePhoto: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                text = if (hasPhoto) "Attached" else "None",
                style = MaterialTheme.typography.labelSmall,
                color = if (hasPhoto) SemiThemeTokens.semantics.freshGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canEdit) {
                OutlinedButton(onClick = onTakePhoto, enabled = !isBusy) {
                    Text("Camera")
                }
                OutlinedButton(onClick = onPickGallery, enabled = !isBusy) {
                    Text("Gallery")
                }
            }
            if (hasPhoto && onViewPhoto != null) {
                TextButton(onClick = onViewPhoto, enabled = !isBusy) {
                    Text("View")
                }
            }
            if (canEdit && hasPhoto && onRemovePhoto != null) {
                TextButton(onClick = onRemovePhoto, enabled = !isBusy) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
fun PhotoViewerDialog(
    title: String,
    householdId: HouseholdId,
    photoId: PhotoId,
    photoStorage: PhotoStorage,
    onDismiss: () -> Unit,
) {
    var retryKey by remember(householdId, photoId) { mutableIntStateOf(0) }
    var isLoading by remember(householdId, photoId, retryKey) { mutableStateOf(true) }
    var bitmap by remember(householdId, photoId, retryKey) { mutableStateOf<ImageBitmap?>(null) }
    var errorMessage by remember(householdId, photoId, retryKey) { mutableStateOf<String?>(null) }

    LaunchedEffect(householdId, photoId, retryKey) {
        isLoading = true
        errorMessage = null
        when (val result = photoStorage.getPhoto(householdId, photoId)) {
            is AppResult.Success -> {
                val decoded = withContext(Dispatchers.Default) {
                    decodeImageBitmap(result.data)
                }
                if (decoded != null) {
                    bitmap = decoded
                } else {
                    errorMessage = "Could not decode photo."
                }
            }
            is AppResult.Failure -> {
                errorMessage = result.error.message
            }
        }
        isLoading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 420.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isLoading -> CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    errorMessage != null -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ErrorBanner(errorMessage!!)
                        TextButton(onClick = { retryKey++ }) {
                            Text("Retry")
                        }
                    }
                    bitmap != null -> Image(
                        bitmap = bitmap!!,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp)),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}
