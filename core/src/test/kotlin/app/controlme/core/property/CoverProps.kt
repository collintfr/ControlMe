package app.controlme.core.property

import app.controlme.core.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

class CoverProps : FunSpec({
    val left = Arb.int(0..7).orNull()
    val cover: Arb<Cover> = Arb.choice(
        Arb.bind(Gens.pkg, Arb.int(0..120), Arb.int(0..20)) { p, s, n -> Effect.Breather(p, s, n) },
        Arb.bind(Gens.pkg, Arb.enum<BlockReason>(), Arb.long().orNull(), left, Arb.boolean()) { p, r, at, n, can -> Effect.Block(p, r, at, n, can) },
        Arb.bind(left, Arb.boolean()) { n, can -> Effect.Guard(n, can) },
        Arb.bind(Gens.target, Arb.string()) { t, what -> Cover.Earn(t, what) },
        Gens.pkg.orNull().map { Cover.Emergency(it) },
    )

    test("a cover is the same after it's saved and read back") {
        checkAll(cover) { CoreJson.decodeFromString<Cover>(CoreJson.encodeToString(it)) shouldBe it }
    }

    test("the reason question fits what the override is for") {
        checkAll(Gens.target, Gens.pkg) { target, what ->
            Copy.whyNeed(target, what) shouldBe when (target) {
                OverrideTarget.Lockdown -> "Why do you need to end lockdown right now?"
                is OverrideTarget.Pending -> "Why do you need this change right now?"
                else -> "Why do you need $what right now?"
            }
        }
    }
})
