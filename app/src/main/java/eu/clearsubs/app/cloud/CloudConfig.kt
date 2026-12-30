package eu.clearsubs.app.cloud

/** In the order in which they are offered. */
enum class CloudService(val title: String) {
    KOOFR("Koofr"),
    GOOGLE_DRIVE("Google Drive"),
    DROPBOX("Dropbox"),
}

/** How clearsubs is registered with the services. A service without its registration is not offered. */
data class CloudConfig(
    val koofrClientId: String = "",
    /** Not a secret in fact: Koofr has no PKCE and lets public apps carry it. */
    val koofrClientSecret: String = "",
    val dropboxAppKey: String = "",
    /** Google knows the app by its package and signing key, so there is no id to put here. */
    val googleRegistered: Boolean = false,
) {
    val services: List<CloudService>
        get() = CloudService.entries.filter {
            when (it) {
                CloudService.KOOFR -> koofrClientId.isNotEmpty() && koofrClientSecret.isNotEmpty()
                CloudService.GOOGLE_DRIVE -> googleRegistered
                CloudService.DROPBOX -> dropboxAppKey.isNotEmpty()
            }
        }

    companion object {
        /**
         * Koofr stays out until its two values are entered here (koofrClientId, koofrClientSecret,
         * from app.koofr.net/developers/apps). The Dropbox app key is public by design.
         */
        val REGISTERED = CloudConfig(
            dropboxAppKey = "rbv6pjfx7h5mlph",
            googleRegistered = true,
        )
    }
}
