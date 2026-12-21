package app.controlme.core

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** A few fixed examples. Most rules are covered by property tests and stories instead. */
class Examples : FunSpec({
    test("the sample GitHub release reads correctly") {
        val r = Updates.parse(javaClass.getResource("/release-sample.json")!!.readText())!!
        r.tag shouldBe "v0.1.1"
        r.assets.map { it.name } shouldBe listOf("controlme-0.1.1.apk", "controlme-0.1.1.apk.sha256")
    }

    test("a sha256 file reads with or without a file name after the hash") {
        val h = "a".repeat(64)
        Updates.parseSha256("$h  controlme-0.1.1.apk\n") shouldBe h
        Updates.parseSha256(h.uppercase()) shouldBe h
        Updates.parseSha256("nope") shouldBe null
    }

    test("durations read the way people say them") {
        Copy.minutes(102) shouldBe "1h 42m"
        Copy.minutes(60) shouldBe "1h"
        Copy.minutes(48) shouldBe "48m"
    }
})
