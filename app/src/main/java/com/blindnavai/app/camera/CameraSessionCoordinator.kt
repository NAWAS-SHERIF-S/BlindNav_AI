package com.blindnavai.app.camera

/**
 * Coordinates exclusive camera ownership across screens (e.g., Navigation Assistant vs
 * Reading Assistant) so outgoing screens never unbind an incoming screen's camera session
 * and stale async camera provider callbacks are safely ignored.
 */
class CameraSessionCoordinator {

    private var activeOwnerId: String? = null
    private var activeMode: CameraMode? = null
    private var currentToken: Long = 0L

    @Synchronized
    fun acquire(ownerId: String, mode: CameraMode): Long {
        currentToken += 1L
        activeOwnerId = ownerId
        activeMode = mode
        return currentToken
    }

    @Synchronized
    fun shouldAccept(ownerId: String, token: Long): Boolean {
        return activeOwnerId == ownerId && currentToken == token
    }

    @Synchronized
    fun isActiveOwner(ownerId: String): Boolean {
        return activeOwnerId == ownerId
    }

    @Synchronized
    fun currentOwner(): String? = activeOwnerId

    @Synchronized
    fun currentMode(): CameraMode? = activeMode

    @Synchronized
    fun releaseIfOwner(ownerId: String): Boolean {
        if (activeOwnerId != ownerId) {
            return false
        }
        activeOwnerId = null
        activeMode = null
        currentToken += 1L
        return true
    }

    @Synchronized
    fun forceReleaseAll() {
        activeOwnerId = null
        activeMode = null
        currentToken += 1L
    }
}
