package com.exmore.app.appcore

/** User-owned Google Drive, backup and sync must remain independent of AppCore policy. */
object AppCoreConnectedGate {
    class UpdateRequired: IllegalStateException("Application update required")
    fun requireAllowed() = Unit
}
