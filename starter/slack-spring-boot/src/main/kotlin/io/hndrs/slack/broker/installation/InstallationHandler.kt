package io.hndrs.slack.broker.installation

/** Called after a successful installation or reinstallation has been saved. */
fun interface InstallationHandler<T : Any> {
    fun onInstallation(installation: Installation, context: T)
}
