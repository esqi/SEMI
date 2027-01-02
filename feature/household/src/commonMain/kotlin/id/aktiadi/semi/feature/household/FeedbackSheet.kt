package id.aktiadi.semi.feature.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.aktiadi.semi.core.model.FeedbackArea
import id.aktiadi.semi.core.model.FeedbackCategory
import id.aktiadi.semi.core.model.FeedbackDraft
import id.aktiadi.semi.core.model.FeedbackLinkBuilder
import id.aktiadi.semi.core.ui.components.ErrorBanner
import id.aktiadi.semi.core.ui.platform.ThemeController
import id.aktiadi.semi.core.ui.platform.rememberFeedbackActions
import id.aktiadi.semi.core.ui.platform.rememberPhotoPickerLauncher

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FeedbackSheet(
    screenName: String,
    defaultArea: FeedbackArea,
    onDismiss: () -> Unit,
    onFeedbackSent: (channel: String, category: FeedbackCategory, hasScreenshot: Boolean) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uriHandler = LocalUriHandler.current
    val themeMode by ThemeController.themeMode.collectAsStateWithLifecycle()
    val feedbackActions = rememberFeedbackActions(screen = screenName, themeMode = themeMode.name)

    var categoryName by rememberSaveable { mutableStateOf(FeedbackCategory.BUG.name) }
    var areaName by rememberSaveable { mutableStateOf(defaultArea.name) }
    var summary by rememberSaveable { mutableStateOf("") }
    var details by rememberSaveable { mutableStateOf("") }
    var screenshotBytes by remember { mutableStateOf<ByteArray?>(null) }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var statusMessage by rememberSaveable { mutableStateOf<String?>(null) }

    val category = FeedbackCategory.entries.firstOrNull { it.name == categoryName } ?: FeedbackCategory.BUG
    val area = FeedbackArea.entries.firstOrNull { it.name == areaName } ?: defaultArea

    val photoPicker = rememberPhotoPickerLauncher(
        onPhotoSelected = { bytes ->
            screenshotBytes = bytes
            errorMessage = null
            statusMessage = "Screenshot attached (${(bytes.size / 1024).coerceAtLeast(1)} KB)."
        },
        onError = { err ->
            errorMessage = err
        },
    )

    fun buildDraft(): FeedbackDraft? {
        val validationError = FeedbackLinkBuilder.validate(summary, details)
        if (validationError != null) {
            errorMessage = validationError
            statusMessage = null
            return null
        }
        errorMessage = null
        return FeedbackDraft(
            category = category,
            area = area,
            summary = summary,
            details = details,
            hasScreenshot = screenshotBytes != null,
            diagnostics = feedbackActions.diagnostics,
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Send Feedback / Report a Bug", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Reports go directly to GitHub/Jira or email — nothing is stored in your household Firestore.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text("Type", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FeedbackCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = cat == category,
                        onClick = { categoryName = cat.name },
                        label = { Text(cat.displayLabel) },
                    )
                }
            }

            Text("Area", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FeedbackArea.entries.forEach { item ->
                    FilterChip(
                        selected = item == area,
                        onClick = { areaName = item.name },
                        label = { Text(item.displayLabel) },
                    )
                }
            }

            OutlinedTextField(
                value = summary,
                onValueChange = {
                    summary = it
                    errorMessage = null
                },
                label = { Text("Short summary *") },
                placeholder = { Text("e.g., Milk count reset after tapping Out") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = details,
                onValueChange = {
                    details = it
                    errorMessage = null
                },
                label = { Text("Details / steps to reproduce") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Screenshot (optional, compressed <= 150 KB)", style = MaterialTheme.typography.labelLarge)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = { photoPicker.launchCamera() }) {
                        Text("Camera")
                    }
                    OutlinedButton(onClick = { photoPicker.launchGallery() }) {
                        Text("Gallery")
                    }
                    if (screenshotBytes != null) {
                        TextButton(
                            onClick = {
                                screenshotBytes = null
                                errorMessage = null
                                statusMessage = null
                            },
                        ) {
                            Text("Remove")
                        }
                    }
                }
                screenshotBytes?.let { bytes ->
                    Text(
                        text = "Attached: ${(bytes.size / 1024).coerceAtLeast(1)} KB JPEG (included via Email/Share; drag into GitHub form if using GitHub).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Diagnostics (No Personal Info)",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        text = feedbackActions.diagnostics.compactSummary(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            errorMessage?.let { ErrorBanner(it) }
            statusMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Button(
                onClick = {
                    val draft = buildDraft() ?: return@Button
                    val url = FeedbackLinkBuilder.buildGitHubIssueUrl(draft)
                    val launched = try {
                        uriHandler.openUri(url)
                        true
                    } catch (_: Exception) {
                        false
                    }
                    if (launched) {
                        statusMessage = if (draft.hasScreenshot) {
                            "Opened GitHub form. Attach your screenshot before submitting."
                        } else {
                            "Opened GitHub form (auto-logged to Jira)."
                        }
                        onFeedbackSent("github", category, draft.hasScreenshot)
                    } else {
                        val _ = feedbackActions.copyToClipboard(FeedbackLinkBuilder.buildCopyableMarkdown(draft))
                        errorMessage = "Could not open browser — report copied to clipboard."
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Open on GitHub (Auto-logs to Jira)")
            }

            OutlinedButton(
                onClick = {
                    val draft = buildDraft() ?: return@OutlinedButton
                    val subject = FeedbackLinkBuilder.buildEmailSubject(draft)
                    val body = FeedbackLinkBuilder.buildEmailBody(draft)
                    val launched = feedbackActions.sendEmail(
                        FeedbackLinkBuilder.SUPPORT_EMAIL,
                        subject,
                        body,
                        screenshotBytes,
                    )
                    if (launched) {
                        statusMessage = "Opening email/share sheet for ${FeedbackLinkBuilder.SUPPORT_EMAIL}."
                        onFeedbackSent("email", category, draft.hasScreenshot)
                    } else {
                        val copied = feedbackActions.copyToClipboard(FeedbackLinkBuilder.buildCopyableMarkdown(draft))
                        statusMessage = if (copied) {
                            "No email app found — report copied to clipboard."
                        } else {
                            "No email app found. Please contact ${FeedbackLinkBuilder.SUPPORT_EMAIL}."
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Send via Email (${FeedbackLinkBuilder.SUPPORT_EMAIL})")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        val draft = buildDraft() ?: return@TextButton
                        val copied = feedbackActions.copyToClipboard(FeedbackLinkBuilder.buildCopyableMarkdown(draft))
                        if (copied) {
                            statusMessage = "Report copied to clipboard."
                            onFeedbackSent("copy", category, draft.hasScreenshot)
                        } else {
                            errorMessage = "Could not copy report to clipboard."
                        }
                    },
                ) {
                    Text("Copy Report")
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
