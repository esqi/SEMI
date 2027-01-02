package id.aktiadi.semi.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.aktiadi.semi.core.ui.platform.CoachMarkId
import id.aktiadi.semi.core.ui.platform.FtueController

class CoachMarkRegistry {
    private val targets = mutableStateMapOf<CoachMarkId, Rect>()

    fun update(id: CoachMarkId, rect: Rect) {
        if (rect.width > 0f && rect.height > 0f && targets[id] != rect) {
            targets[id] = rect
        }
    }

    fun remove(id: CoachMarkId) {
        targets.remove(id)
    }

    fun get(id: CoachMarkId): Rect? = targets[id]
}

val LocalCoachMarkRegistry = compositionLocalOf<CoachMarkRegistry?> { null }

fun Modifier.coachMarkTarget(id: CoachMarkId): Modifier = this then CoachMarkTargetElement(id)

private data class CoachMarkTargetElement(
    val id: CoachMarkId,
) : ModifierNodeElement<CoachMarkTargetNode>() {
    override fun create(): CoachMarkTargetNode = CoachMarkTargetNode(id)

    override fun update(node: CoachMarkTargetNode) {
        node.updateId(id)
    }
}

private class CoachMarkTargetNode(
    private var id: CoachMarkId,
) : Modifier.Node(),
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    private var lastRegistry: CoachMarkRegistry? = null

    fun updateId(newId: CoachMarkId) {
        if (id != newId) {
            lastRegistry?.remove(id)
            id = newId
            if (isAttached) {
                val registry = currentValueOf(LocalCoachMarkRegistry)
                lastRegistry = registry
                val coords = requireLayoutCoordinates()
                if (coords.isAttached) {
                    registry?.update(id, coords.boundsInRoot())
                }
            }
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val registry = currentValueOf(LocalCoachMarkRegistry)
        if (lastRegistry != null && lastRegistry !== registry) {
            lastRegistry?.remove(id)
        }
        lastRegistry = registry
        registry?.update(id, coordinates.boundsInRoot())
    }

    override fun onDetach() {
        lastRegistry?.remove(id)
        lastRegistry = null
    }
}

@Composable
fun CoachMarkEffect(
    id: CoachMarkId,
    condition: Boolean = true,
) {
    val registry = LocalCoachMarkRegistry.current
    val hasTarget by remember(registry, id) {
        derivedStateOf { registry?.get(id) != null }
    }
    LaunchedEffect(id, condition, hasTarget) {
        if (condition && hasTarget) {
            FtueController.enqueueIfUnseen(id)
        }
    }
}

@Composable
fun CoachMarkHost(
    onStepDismissed: (CoachMarkId) -> Unit = {},
    onTourSkipped: () -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val registry = remember { CoachMarkRegistry() }

    CompositionLocalProvider(LocalCoachMarkRegistry provides registry) {
        Box(modifier = modifier.fillMaxSize()) {
            content()
            CoachMarkOverlayLayer(
                registry = registry,
                onStepDismissed = onStepDismissed,
                onTourSkipped = onTourSkipped,
            )
        }
    }
}

@Composable
private fun CoachMarkOverlayLayer(
    registry: CoachMarkRegistry,
    onStepDismissed: (CoachMarkId) -> Unit,
    onTourSkipped: () -> Unit,
) {
    val ftueState by FtueController.state.collectAsStateWithLifecycle()
    val activeId = ftueState.activeCoachMark
    val targetRect = activeId?.let { registry.get(it) }
    LaunchedEffect(activeId, targetRect) {
        if (activeId != null && targetRect == null) {
            FtueController.deferActive()
        }
    }
    if (activeId != null && targetRect != null) {
        CoachMarkOverlay(
            coachMark = activeId,
            targetRect = targetRect,
            onGotIt = {
                val dismissed = FtueController.dismissActive()
                if (dismissed != null) onStepDismissed(dismissed)
            },
            onSkipAll = {
                FtueController.skipAllCoachMarks()
                onTourSkipped()
            },
        )
    }
}

@Composable
private fun CoachMarkOverlay(
    coachMark: CoachMarkId,
    targetRect: Rect,
    onGotIt: () -> Unit,
    onSkipAll: () -> Unit,
) {
    val density = LocalDensity.current
    val spotlightPaddingPx = with(density) { 8.dp.toPx() }
    val spotlightRadiusPx = with(density) { 14.dp.toPx() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(coachMark) {
                detectTapGestures(onTap = { onGotIt() })
            },
    ) {
        val totalHeightPx = with(density) { maxHeight.toPx() }
        val placeCardAbove = targetRect.center.y > totalHeightPx * 0.55f

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
        ) {
            drawRect(color = Color.Black.copy(alpha = 0.62f))
            val left = (targetRect.left - spotlightPaddingPx).coerceAtLeast(0f)
            val top = (targetRect.top - spotlightPaddingPx).coerceAtLeast(0f)
            val width = (targetRect.width + spotlightPaddingPx * 2f).coerceAtMost(size.width - left)
            val height = (targetRect.height + spotlightPaddingPx * 2f).coerceAtMost(size.height - top)
            drawRoundRect(
                color = Color.Transparent,
                topLeft = Offset(left, top),
                size = Size(width, height),
                cornerRadius = CornerRadius(spotlightRadiusPx, spotlightRadiusPx),
                blendMode = BlendMode.Clear,
            )
        }

        val cardAlignment = if (placeCardAbove) Alignment.TopCenter else Alignment.BottomCenter
        ElevatedCard(
            modifier = Modifier
                .align(cardAlignment)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = coachMark.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = coachMark.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onSkipAll) {
                        Text("Skip tips")
                    }
                    Button(onClick = onGotIt) {
                        Text("Got it")
                    }
                }
            }
        }
    }
}
