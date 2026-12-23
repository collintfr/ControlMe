package app.controlme.core

/** Apps that other apps open to finish a job, like a file picker. */
object Helpers {
    /**
     * Android's own screens that apps open, like the file picker. The picker is also named "Files", but it's a
     * separate app from Files by Google. Most of these have no icon, so you can't set rules for them.
     * ControlMe never blocks them.
     */
    val systemScreens = setOf(
        "com.google.android.documentsui", "com.android.documentsui",
        "com.google.android.providers.media.module", "com.android.providers.media.module", "com.android.providers.media",
        "com.android.intentresolver", "com.google.android.gms", "com.android.credentialmanager",
        "com.android.companiondevicemanager", "com.android.printspooler", "com.android.vpndialogs",
        "com.android.certinstaller", "com.android.captiveportallogin",
    )
}
