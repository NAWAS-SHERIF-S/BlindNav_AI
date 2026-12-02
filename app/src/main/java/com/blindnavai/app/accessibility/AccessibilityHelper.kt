package com.blindnavai.app.accessibility

import android.content.Context
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

object AccessibilityHelper {
    fun isTalkBackActive(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        return manager?.isEnabled == true && manager.isTouchExplorationEnabled
    }

    fun announce(view: View?, text: String) {
        if (view == null || text.isBlank()) return
        val manager = view.context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        if (manager?.isEnabled != true) return
        @Suppress("DEPRECATION")
        view.announceForAccessibility(text)
        view.sendAccessibilityEvent(AccessibilityEvent.TYPE_ANNOUNCEMENT)
    }
}

fun Modifier.accessibleButtonSemantics(description: String): Modifier = semantics(mergeDescendants = true) {
    contentDescription = description
    role = Role.Button
}

fun Modifier.accessibleHeading(): Modifier = semantics {
    heading()
}
