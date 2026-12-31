package app.controlme.core.property

import app.controlme.core.*
import io.github.z4kn4fein.semver.Version
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

class UpdateProps : FunSpec({
    val ver: Arb<Version> = arbitrary {
        Version(Arb.int(0..3).bind(), Arb.int(0..3).bind(), Arb.int(0..3).bind(),
            Arb.element(listOf(null, "alpha", "alpha.1", "beta", "beta.2", "rc.1", "rc.10")).bind())
    }

    test("versions survive printing and parsing") {
        checkAll(ver) { v -> Updates.parseVersion(v.toString()) shouldBe v; Updates.parseVersion("v$v") shouldBe v }
    }

    test("version order is consistent") {
        checkAll(ver, ver, ver) { a, b, c ->
            Integer.signum(a.compareTo(b)) shouldBe -Integer.signum(b.compareTo(a))
            if (a <= b && b <= c) (a <= c) shouldBe true
            (a.compareTo(b) == 0) shouldBe (a == b)
        }
    }

    test("a pre-release comes before its plain version") {
        checkAll(ver) { v -> (v.copy(preRelease = "rc.1") < v.copy(preRelease = null)) shouldBe true }
    }

    fun release(tag: String) = """{"tag_name":"$tag","draft":false,"prerelease":false,
        "assets":[{"name":"controlme-$tag.apk","browser_download_url":"https://x/a.apk","size":1},
                  {"name":"controlme-$tag.apk.sha256","browser_download_url":"https://x/a.sha","size":1}]}"""

    test("the updater only offers newer versions") {
        checkAll(ver.filter { it.preRelease == null }, ver.filter { it.preRelease == null }) { cur, latest ->
            val d = Updates.decide(cur.toString(), Fetch.Ok(release("v$latest")))
            if (latest > cur) d.shouldBeInstanceOf<UpdateDecision.Available>().version shouldBe latest.toString()
            else d shouldBe UpdateDecision.UpToDate
        }
    }

    test("a private or missing repo means 'can't check', never a crash") {
        checkAll(ver, Arb.string(0..200)) { cur, junk ->
            Updates.decide(cur.toString(), Fetch.NotFound) shouldBe UpdateDecision.CantCheck
            Updates.decide(cur.toString(), Fetch.Failed) shouldBe UpdateDecision.CantCheck
            Updates.decide(cur.toString(), Fetch.Ok(junk)) // must not throw
        }
    }
})
