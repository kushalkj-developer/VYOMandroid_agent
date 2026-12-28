package com.example.vyomcore

import com.example.accessibility.AgentCursorController

/**
 * Live cursor workflow reporter connecting [VyomRouter] stages directly to
 * the real on-screen [AgentCursorController] reticle badge.
 */
object VyomCursorWorkflowReporter {
    fun report(stageBadge: String, isAlert: Boolean = false) {
        AgentCursorController.showTransientAction(
            badge = stageBadge,
            isAlert = isAlert,
            glideDurationMs = 90L,
            autoHideMs = if (isAlert) 3_200L else 2_000L,
        )
    }
}
