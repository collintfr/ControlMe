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
        for (d in stepDays(plan, today)) {
            if (d <= rec.decidedThrough) continue
            val overDays = (d - 7 until d).count { day ->
                day >= plan.startDay && usedOn(day) > limitOn(plan, day, rec.skipped)
            }
            rec = if (overDays >= n) rec.copy(skipped = rec.skipped + d) else rec
        }
        return rec.copy(decidedThrough = maxOf(rec.decidedThrough, today))
    }
}
