package id.aktiadi.semi.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import id.aktiadi.semi.WidgetStockActions

val IngredientIdParam = ActionParameters.Key<String>("ingredient_id")

class QuickSubtractActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val ingredientId = parameters[IngredientIdParam] ?: return
        val _ = WidgetStockActions.subtract(ingredientId, platform = "android_glance")
        QuickSubtractWidget().updateAll(context)
    }
}

class QuickUndoActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val _ = WidgetStockActions.undoLast(platform = "android_glance")
        QuickSubtractWidget().updateAll(context)
    }
}

class QuickRefreshActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val _ = WidgetStockActions.refresh()
        QuickSubtractWidget().updateAll(context)
    }
}
