package app.controlme.core

/** Pure step-down math. Steps happen at the start of each [StepDownPlan.stepDow] after the start day. */
object StepDown {
    /** A pace step uses the time you stayed within on this many of the last 7 days. */
    const val PACE_DAYS = 5
    /** A pace step always drops at least this many minutes, so the plan keeps moving. */
    const val PACE_LEAST_MIN = 5
    /** A pace step drops at most this share of your limit, so one light week can't cut it too far. */
    const val PACE_MOST_PCT = 20

    fun step(limit: Int, plan: StepDownPlan): Int {
        if (limit <= plan.floorMin) return limit
        val next = when (val a = plan.amount) {
            is StepAmount.Percent -> ((limit.toLong() * (100 - a.pct.coerceIn(0, 100)) + 50) / 100).toInt()
            is StepAmount.Minutes -> limit - a.min.coerceAtLeast(0)
            // Until the week is over, only the smallest step is certain.
            StepAmount.Pace -> limit - PACE_LEAST_MIN
        }
        return maxOf(plan.floorMin, minOf(limit, next))
    }

    /** The next limit for a [StepAmount.Pace] plan, from the minutes you used on each of the last 7 days. */
    fun pace(limit: Int, plan: StepDownPlan, lastWeek: List<Long>): Int {
        val slowest = step(limit, plan)
        if (lastWeek.size < 7) return slowest
        val usual = lastWeek.sorted()[PACE_DAYS - 1].coerceIn(0L, limit.toLong()).toInt()
        val lowest = limit - (limit.toLong() * PACE_MOST_PCT / 100).toInt()
        return minOf(slowest, maxOf(usual, lowest, plan.floorMin))
    }

    /** Step days after the start, up to and including [day]. */
    fun stepDays(plan: StepDownPlan, day: Int): List<Int> {
        if (day <= plan.startDay) return emptyList()
        val first = plan.startDay + 1 + Math.floorMod(plan.stepDow - Time.dow(plan.startDay + 1), 7)
        return (first..day step 7).toList()
    }

    /** The limit in force on [day]. [skipped] holds step days that were paused. */
    fun limitOn(plan: StepDownPlan, day: Int, skipped: Set<Int> = emptySet()): Int = limitOn(plan, day, PlanRecord(day, skipped))

    /** The limit in force on [day], given what happened on past step days. */
    fun limitOn(plan: StepDownPlan, day: Int, record: PlanRecord?): Int =
        stepDays(plan, day).fold(plan.startMin) { limit, d ->
            when {
                record != null && d in record.skipped -> limit
                plan.amount == StepAmount.Pace -> record?.paced?.get(d)?.let { minOf(limit, it) } ?: step(limit, plan)
                else -> step(limit, plan)
            }
        }

    /** Limits for [count] days from [fromDay], with no skips after [fromDay]. Faster than calling [limitOn] per day. */
    fun limits(plan: StepDownPlan, fromDay: Int, count: Int, record: PlanRecord? = null): IntArray {
        val out = IntArray(count)
        var limit = limitOn(plan, fromDay, record)
        for (i in 0 until count) {
            val d = fromDay + i
            if (i > 0 && d > plan.startDay && Time.dow(d) == plan.stepDow) limit = step(limit, plan)
            out[i] = limit
        }
        return out
    }

    /** The next step after [day] and the limit it brings, if any step is left. */
    fun nextStep(plan: StepDownPlan, day: Int, record: PlanRecord? = null): Pair<Int, Int>? {
        val now = limitOn(plan, day, record)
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
        val pace = plan.amount == StepAmount.Pace
        val n = plan.pauseIfOverDays
        if (n == null && !pace) return rec.copy(decidedThrough = maxOf(rec.decidedThrough, today))
        val todo = stepDays(plan, today).filter { it > rec.decidedThrough }
        if (todo.isNotEmpty()) {
            // The limit is the same on all 7 days before a step, so track it as we go.
            var limit = limitOn(plan, todo.first() - 1, rec)
            for (d in todo) {
                val week = (d - 7 until d).filter { it >= plan.startDay }.map(usedOn)
                when {
                    n != null && week.count { it > limit } >= n -> rec = rec.copy(skipped = rec.skipped + d)
                    pace -> { limit = pace(limit, plan, week); rec = rec.copy(paced = rec.paced + (d to limit)) }
                    else -> limit = step(limit, plan)
                }
            }
        }
        return rec.copy(decidedThrough = maxOf(rec.decidedThrough, today))
    }

    /**
     * The same plan, starting over [today] from the limit you have now. Change a plan from here, so an edit
     * only affects the steps ahead and never your limit today.
     */
    fun fromToday(plan: StepDownPlan, record: PlanRecord?, today: Int): StepDownPlan =
        if (today <= plan.startDay) plan else plan.copy(startMin = limitOn(plan, today, record), startDay = today)

    /** The fewest even minutes a week that get from [limit] to [floor] in [weeks] steps. */
    fun minutesFor(limit: Int, floor: Int, weeks: Int): Int {
        val w = weeks.coerceAtLeast(1)
        return ((limit - floor).coerceAtLeast(0) + w - 1) / w
    }

    /** The day you reach your stopping point if no step is skipped, or null if that's over [maxWeeks] away. */
    fun finishDay(plan: StepDownPlan, record: PlanRecord?, today: Int, maxWeeks: Int = 520): Int? {
        var limit = limitOn(plan, today, record)
        if (limit <= plan.floorMin) return today
        for (d in stepDays(plan, maxOf(today, plan.startDay) + maxWeeks * 7).filter { it > today }) {
            val next = step(limit, plan)
            if (next == limit) return null
            limit = next
            if (limit <= plan.floorMin) return d
        }
        return null
    }

    /** Rounds up to 5 minutes. */
    fun roundedUp(min: Int): Int = (min + 4) / 5 * 5

    /**
     * A plan from what you use now down to your goal: start at [currentMin] rounded up to 5 minutes,
     * drop 10% a week, and stop at [goalMin]. Steps happen on the same weekday as [today].
     */
    fun toward(currentMin: Int, goalMin: Int, today: Int): StepDownPlan = StepDownPlan(
        startMin = maxOf(goalMin, roundedUp(currentMin)),
        startDay = today,
        amount = StepAmount.Percent(10),
        floorMin = goalMin,
        stepDow = Time.dow(today),
    )
}
