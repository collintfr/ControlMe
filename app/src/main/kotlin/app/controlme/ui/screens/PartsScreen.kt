package app.controlme.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.controlme.core.*
import app.controlme.core.State
import app.controlme.engine
import app.controlme.engine.AppInfo
import app.controlme.ui.*
import app.controlme.ui.cover.CoverActivity
import app.controlme.ui.theme.Palette

private val NIGHT = TimeWindow(22 * 60, 7 * 60)
private val NOON = TimeWindow(12 * 60, 13 * 60)

/** Marks an app that has a part ControlMe can block, and says what's set. */
@Composable
fun FeedMark(feed: Feed, r: FeedRules) = Hint("◧ " + Copy.feedMark(feed, r), color = if (r.active) Palette.Accent else Palette.Dim)

/** Every part of an app that ControlMe can block, for the apps you have. */
@Composable
fun PartsScreen(go: (Route) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val now = rememberState().rules
    val state = rememberPlanned()
    ScrollingScreen {
        ScreenTitle(Copy.PARTS_TITLE, Copy.PARTS_SUB, onBack = back)
        PartsList(state.rules, rememberApps(), onOpen = { go(Route.Part(it)) }, state, now, onEdit = context::edit)
        WaitingChanges(state) { it is Edit.SetFeed || it is Edit.SetFeedTimer }
        Gap()
        WaitNote()
    }
}

/** The list itself, which setup uses too. [now] is the rules in force, and [state] says when waiting changes start. The switch blocks a feed; tapping a row opens its other rules. */
@Composable
fun PartsList(rules: Rules, apps: List<AppInfo>, onOpen: (Feed?) -> Unit, state: State = State(), now: Rules = rules, onEdit: (Edit) -> Unit) {
    val mine = apps.mapNotNull { a -> Feed.of(a.pkg)?.let { it to a } }.distinctBy { it.first }.sortedBy { it.second.label }
    if (mine.isEmpty()) return InfoNote(Copy.PARTS_NONE)

    fun color(r: FeedRules) = if (r.active) Palette.Accent else Palette.Muted
    SectionLabel(Copy.PARTS_YOUR_APPS)
    RowsCard {
        for ((feed, app) in mine) {
            val r = Feeds.rules(rules, feed)
            Starts(state, { it.key == Edit.SetFeed(feed, r).key }) { SwitchRow(Copy.feedName(feed), "${app.label} · ${Copy.feedSummary(r, feed)}", r.blocked, color(r), { onOpen(feed) }, app.pkg, was(Feeds.rules(now, feed), r) { Copy.feedSummary(it, feed) }) {
                onEdit(Edit.SetFeed(feed, r.copy(blocked = it)))
            } }
        }
    }
    SectionLabel(Copy.PARTS_TOGETHER)
    RowsCard {
        val all = rules.allFeeds
        Starts(state, { it.key == Edit.SetFeed(null, all).key }) {
            SettingRow(Copy.feedName(null), Copy.feedSummary(all, null).replaceFirstChar(Char::uppercase), color(all), { onOpen(null) },
                was = was(now.allFeeds, all) { Copy.feedSummary(it, null) }) { Chevron() }
        }
        SwitchRow(Copy.FEED_TIMER, Copy.FEED_TIMER_SUB, rules.feedTimer) { onEdit(Edit.SetFeedTimer(it)) }
    }
    Gap()
    InfoNote(Copy.PARTS_HOW)
    Hint(Copy.PARTS_NOTE, Modifier.padding(8.dp))
}

/** Rules for one feed, or for all feeds together if [feed] is null. */
@Composable
fun FeedScreen(feed: Feed?, back: () -> Unit) {
    val context = LocalContext.current
    val env = context.engine.env
    val inForce = rememberState()
    val state = rememberPlanned()
    val now = rememberNow()
    val old = Feeds.rules(inForce.rules, feed)
    val r = Feeds.rules(state.rules, feed)
    val set: (FeedRules) -> Unit = { context.edit(Edit.SetFeed(feed, it)) }

    Starts(state, { it.key == Edit.SetFeed(feed, r).key }) { ScrollingScreen {
        val sub = when {
            feed == null -> Copy.PARTS_TOGETHER_HELP
            r.active -> Copy.feedToday(Feeds.usedMs(state, Time.day(now, env.zone), feed, r.includeStories))
            else -> Copy.PARTS_SUB
        }
        ScreenTitle(Copy.feedName(feed), sub, onBack = back)
        if (feed != null) Feeds.check(env, inForce, feed, story = false, message = false, at = now)?.let { ClosedNowCard(feed, it) }

        CardBox { RuleRow(Copy.FEED_BLOCK, Copy.FEED_BLOCK_SUB, r.blocked, was = was(old.blocked, r.blocked, Copy::onOff)) { set(r.copy(blocked = it)) } }
        // A blocked feed never opens, so limits wouldn't do anything.
        if (!r.blocked) {
            SectionLabel(Copy.RULES_TURN_ON_ANY_YOU)
            RowsCard {
                NumberRule(Copy.DAILY_TIME_LIMIT, r.dailyLimitMin, 15, 5..240, 5, Copy::aDay, Copy::minutes, now = old.dailyLimitMin) { set(r.copy(dailyLimitMin = it)) }
                IntervalRule(r.interval, old.interval) { set(r.copy(interval = it)) }
                BlockedTimesRule(r.blockedTimes, old.blockedTimes) { set(r.copy(blockedTimes = it)) }
            }
        }
        val stories = feed?.hasStories != false
        val messages = feed?.hasMessages != false
        if (r.active && (stories || messages)) {
            Gap()
            RowsCard {
                if (stories) RuleRow(Copy.FEED_STORIES, Copy.FEED_STORIES_SUB, r.includeStories, was = was(old.includeStories, r.includeStories, Copy::onOff)) { set(r.copy(includeStories = it)) }
                if (messages) RuleRow(Copy.FEED_MESSAGES, Copy.FEED_MESSAGES_SUB, r.allowMessages, was = was(old.allowMessages, r.allowMessages, Copy::onOff)) { set(r.copy(allowMessages = it)) }
            }
        }
        WaitingChanges(state) { it.key == Edit.SetFeed(feed, r).key }
        Gap()
        WaitNote()
    } }
}

@Composable
private fun ClosedNowCard(feed: Feed, closed: FeedBlock) {
    val context = LocalContext.current
    PaddedCard(Modifier.padding(bottom = 12.dp)) {
        Text(Copy.FEED_CLOSED_NOW, fontWeight = FontWeight.SemiBold)
        Hint(Copy.feedBlockBody(closed, context.engine.env.zone) + " " + Copy.FEED_CLOSED_BODY)
        val earn = { CoverActivity.show(context, Cover.Earn(OverrideTarget.FeedPart(feed), Copy.feedName(feed))) }
        OutlinedButton(earn, Modifier.padding(top = 8.dp)) { Text(Copy.EARN) }
    }
}

@Composable
private fun IntervalRule(interval: FeedInterval?, now: FeedInterval?, onSet: (FeedInterval?) -> Unit) = Column {
    RuleRow(Copy.FEED_INTERVAL, interval?.let(Copy::feedInterval) ?: Copy.OFF, interval != null, was = was(now, interval) { it?.let(Copy::feedInterval) ?: Copy.OFF }) { onSet(if (it) FeedInterval(5, 60) else null) }
    if (interval == null) return@Column
    NumberRow(Copy.FEED_INTERVAL_ALLOW, interval.allowMin, 1..60, 1, Copy::minutes) { onSet(interval.copy(allowMin = it)) }
    NumberRow(Copy.FEED_INTERVAL_EVERY, interval.everyMin, 15..480, 15, Copy::minutes) { onSet(interval.copy(everyMin = it)) }
}

@Composable
private fun BlockedTimesRule(times: List<TimeWindow>, now: List<TimeWindow>, onSet: (List<TimeWindow>) -> Unit) = Column {
    /** The time to change, or one past the end to add one. */
    var picked by remember { mutableStateOf<Int?>(null) }
    RuleRow(Copy.FEED_TIMES, if (times.isEmpty()) Copy.OFF else Copy.ruleCount(times.size), times.isNotEmpty(),
        was = was(now, times) { it.joinToString(transform = Copy::span).ifEmpty { Copy.OFF } }) {
        onSet(if (it) listOf(NIGHT) else emptyList())
    }
    times.forEachIndexed { i, w ->
        SettingRow(Copy.span(w), onClick = { picked = i }) {
            TextButton({ onSet(times - w) }) { Text(Copy.REMOVE, color = Palette.Muted) }
        }
    }
    if (times.isNotEmpty()) TextButton({ picked = times.size }, Modifier.padding(horizontal = 4.dp)) { Text(Copy.FEED_ADD_TIME) }
    picked?.let { i ->
        WindowDialog(Copy.FEED_TIMES, times.getOrNull(i) ?: NOON, { picked = null }) {
            onSet((times.take(i) + it + times.drop(i + 1)).distinct())
        }
    }
}
