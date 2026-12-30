package eu.clearsubs.app.info

import eu.clearsubs.app.R

/** What the shared info page (InfoScreen.kt) shows about this app. */
val ThisApp = InfoApp(
    name = "clearsubs",
    icon = R.drawable.ic_launcher_foreground,
    websiteLanguages = setOf(
        "en", "de", "ar", "es", "fr", "hi", "id", "it", "nl", "pl", "pt-br", "ru", "sl", "tr", "uk", "zh-hans", "zh-hant",
    ),
    // From `gradlew :app:dependencies --configuration releaseRuntimeClasspath`.
    libraries = listOf(
        InfoLibrary("Jetpack Compose, Material 3", Apache2),
        InfoLibrary(
            "AndroidX Activity, Annotation, Arch Core, Autofill, Collection, Concurrent, Core, CustomView, " +
                "DataStore, Emoji2, Fragment, Graphics, Interpolator, Lifecycle, Loader, Navigation, NavigationEvent, " +
                "ProfileInstaller, Room, SavedState, SQLite, Startup, Tracing, VersionedParcelable, ViewPager, Window",
            Apache2,
        ),
        InfoLibrary("Kotlin Standard Library", Apache2),
        InfoLibrary("kotlinx.coroutines, kotlinx.serialization", Apache2),
        InfoLibrary("JetBrains Annotations", Apache2),
        InfoLibrary("Guava ListenableFuture", Apache2),
        InfoLibrary("JSpecify", Apache2),
        InfoLibrary("Okio", Apache2),
        InfoLibrary("Protocol Buffers (AndroidX DataStore)", Protobuf),
        InfoLibrary("Google Play services (sign-in for Google Drive)", InfoLicense("Android Software Development Kit License", null)),
    ),
)
