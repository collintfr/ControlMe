package app.controlme.core

/**
 * Apps that other apps open to finish a job, like a file picker or a browser. While one is open, its time
 * counts on the app that opened it. The shell adds the phone's browsers and pickers to these lists.
 */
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

    val fileApps = setOf(
        "com.google.android.apps.nbu.files", "com.sec.android.app.myfiles", "com.mi.android.globalFileexplorer",
        "com.android.fileexplorer", "com.coloros.filemanager", "com.oneplus.filemanager",
    )

    /** Why [pkg] can't open even when another app opens it: it's banned, or it isn't allowed during lockdown. */
    fun ownBlock(env: Env, state: State, pkg: String, at: Long): BlockReason? =
        (Gate.check(env, state, pkg, at, newOpen = false) as? Verdict.Block)?.reason
            ?.takeIf { it == BlockReason.Banned || it == BlockReason.Lockdown }

    /** True if [pkg]'s time can count on the app that opened it. */
    fun canHelp(env: Env, state: State, pkg: String, at: Long): Boolean =
        pkg != env.self && pkg in env.helpers && ownBlock(env, state, pkg, at) == null
}
