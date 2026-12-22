package app.controlme.core

/** Pure step-down math. Steps happen at the start of each [StepDownPlan.stepDow] after the start day. */
object StepDown {
    fun step(limit: Int, plan: StepDownPlan): Int {
        if (limit <= plan.floorMin) return limit
        val next = when (val a = plan.amount) {
            is StepAmount.Percent -> ((limit.toLong() * (100 - a.pct.coerceIn(0, 100)) + 50) / 100).toInt()
            is StepAmount.Minutes -> limit - a.min.coerceAtLeast(0)
        }
        return maxOf(plan.floorMin, minOf(limit, next))
    }

    /** Step days after the start, up to and including [day]. */
    fun stepDays(plan: StepDownPlan, day: Int): List<Int> {
        if (day <= plan.startDay) return emptyList()
        val first = plan.startDay + 1 + Math.floorMod(plan.stepDow - Time.dow(plan.startDay + 1), 7)
        return (first..day step 7).toList()
    }

    /** The limit in force on [day]. [skipped] holds step days that were paused. */
    fun limitOn(plan: StepDownPlan, day: Int, skipped: Set<Int> = emptySet()): Int =
        stepDays(plan, day).fold(plan.startMin) { limit, d -> if (d in skipped) limit else step(limit, plan) }

    /** Limits for [count] days from [fromDay], with no skipped steps. Faster than calling [limitOn] per day. */
    fun limits(plan: StepDownPlan, fromDay: Int, count: Int): IntArray {
        val out = IntArray(count)
        var limit = limitOn(plan, fromDay)
        for (i in 0 until count) {
            val d = fromDay + i
            if (i > 0 && d > plan.startDay && Time.dow(d) == plan.stepDow) limit = step(limit, plan)
            out[i] = limit
        }
        return out
    }

    /** The next step after [day] and the limit it brings, if any step is left. */
    fun nextStep(plan: StepDownPlan, day: Int, skipped: Set<Int> = emptySet()): Pair<Int, Int>? {
        val now = limitOn(plan, day, skipped)
        val next = step(now, plan)
        if (next == now) return null
        val stepDay = stepDays(plan, day + 7).firstOrNull { it > day } ?: return null
        return stepDay to next
    }

    /**
     * Decides each step day from [record].decidedThrough+1 to [today]. A step is skipped when the plan
     * pauses and you went over on enough of the 7 days before it. [usedOn] gives minutes used on a day.
     */
    fun decide(plan: StepDownPlan, record: PlanRecord?, today: Int, usedOn: (Int) -> Long): PlanRecord {
        var rec = record ?: PlanRecord(decidedThrough = plan.startDay)
        val n = plan.pauseIfOverDays ?: return rec.copy(decidedThrough = maxOf(rec.decidedThrough, today))
        val todo = stepDays(plan, today).filter { it > rec.decidedThrough }
        if (todo.isNotEmpty()) {
            // The limit is the same on all 7 days before a step, so track it as we go.
            var limit = limitOn(plan, todo.first() - 1, rec.skipped)
            for (d in todo) {
                val overDays = (d - 7 until d).count { day -> day >= plan.startDay && usedOn(day) > limit }
                if (overDays >= n) rec = rec.copy(skipped = rec.skipped + d) else limit = step(limit, plan)
            }
        }
        return rec.copy(decidedThrough = maxOf(rec.decidedThrough, today))
    }

    /**
     * A plan from what you use now down to your goal: start at [currentMin] rounded up to 5 minutes,
     * drop 10% a week, and stop at [goalMin]. Steps happen on the same weekday as [today].
     */
    fun toward(currentMin: Int, goalMin: Int, today: Int): StepDownPlan = StepDownPlan(
        startMin = maxOf(goalMin, (currentMin + 4) / 5 * 5),
        startDay = today,
        amount = StepAmount.Percent(10),
        floorMin = goalMin,
        stepDow = Time.dow(today),
    )
}
