package com.blindnavai.app.camera

enum class CameraMode {
    NAVIGATION_ANALYSIS,
    READING_CAPTURE
}

sealed class CameraSessionStatus {
    data object Idle : CameraSessionStatus()
    data class Initializing(val mode: CameraMode) : CameraSessionStatus()
    data class Active(
        val mode: CameraMode,
        val hasFlashUnit: Boolean,
        val isTorchEnabled: Boolean
    ) : CameraSessionStatus()

    data class Unavailable(val reason: String) : CameraSessionStatus()
    data class Error(val message: String) : CameraSessionStatus()
}
