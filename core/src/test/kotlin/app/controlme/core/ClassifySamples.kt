package app.controlme.core

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Sample apps that aren't on the known list, with the group a person would pick. */
class ClassifySamples : FunSpec({
    val c = Clusters
    val samples = listOf(
        InstalledApp("com.acme.metro", "Metro Transit", AppCategory.Maps) to c.TRANSIT,
        InstalledApp("org.city.bus.tracker", "City Bus Tracker", AppCategory.Maps) to c.TRANSIT,
        InstalledApp("com.firstlocal.mobile", "First Local Bank", AppCategory.Productivity) to c.MONEY,
        InstalledApp("com.acme.wallet", "Acme Pay", null, setOf(AppSignal.TapToPay)) to c.MONEY,
        InstalledApp("com.secure.vpn", "Super VPN", AppCategory.Productivity) to c.TOOLS,
        InstalledApp("com.voice.recorder", "Voice Recorder", AppCategory.Audio) to c.TOOLS,
        InstalledApp("com.studio.spacerun", "Space Run", null, setOf(AppSignal.GameEngine)) to c.GAMES,
        InstalledApp("com.local.radio", "KXYZ 98.1", null, setOf(AppSignal.PlaysMedia)) to c.MUSIC,
        InstalledApp("com.tiny.browser", "Tiny", null, setOf(AppSignal.Browser)) to c.BROWSERS,
        InstalledApp("com.acme.mail", "Acme Mail", AppCategory.Productivity, setOf(AppSignal.OpensEmailLinks)) to c.EMAIL,
        InstalledApp("com.yoga.daily", "Daily Yoga", null, setOf(AppSignal.HealthData)) to c.HEALTH,
        InstalledApp("com.pizzaplace.order", "Pizza Place", null) to c.FOOD,
        InstalledApp("com.vendor.clock", "Clock", null, setOf(AppSignal.Alarm, AppSignal.SystemApp)) to c.TOOLS,
        InstalledApp("com.vendor.gallery", "Gallery", AppCategory.Image, setOf(AppSignal.OpensPhotos, AppSignal.SystemApp)) to c.PHOTOS,
    )
    for ((a, want) in samples) test("${a.label} goes to ${want.name}") { c.kindOf(a) shouldBe want }

    // A loose category alone isn't enough: many Productivity apps aren't about notes or docs.
    test("a Productivity category alone doesn't pick a group") {
        c.kindOf(InstalledApp("com.acme.thing", "Thing", AppCategory.Productivity)) shouldBe null
    }
    test("an app with no clues stays out of every group") {
        c.kindOf(InstalledApp("com.acme.zzz", "Zzz")) shouldBe null
    }
})
