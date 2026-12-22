package app.controlme.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.controlme.core.*
import app.controlme.engine
import app.controlme.engine.AppInfo
import app.controlme.ui.*
import app.controlme.ui.cover.CoverActivity
import app.controlme.ui.cover.CoverRequest
import app.controlme.ui.theme.Palette

/** Marks an app that has a part ControlMe can block, and says what's set. */
@Composable
fun FeedMark(feed: Feed, r: FeedRules) = Text(
    "◧ " + Copy.feedMark(feed, r), color = if (r.active) Palette.Accent else Palette.Dim, style = MaterialTheme.typography.bodySmall,
)

/** Every part of an app that ControlMe can block, for the apps you have. */
@Composable
fun PartsScreen(go: (Route) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val state = rememberState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        ScreenTitle(Copy.PARTS_TITLE, Copy.PARTS_SUB, onBack = back)
        PartsList(state.rules, rememberApps(), onOpen = { go(Route.Part(it)) }) { context.edit(it) }
        val waiting = state.pending.filter { it.edit is Edit.SetFeed || it.edit is Edit.SetFeedTimer }
        if (waiting.isNotEmpty()) { Spacer(Modifier.height(12.dp)); PendingCards(waiting) }
        Spacer(Modifier.height(12.dp))
        WaitNote(state)
        Spacer(Modifier.height(24.dp))
    }
}

/** The list itself, which setup uses too. The switch blocks a feed; tapping a row opens its other rules. */
@Composable
fun PartsList(rules: Rules, apps: List<AppInfo>, onOpen: (Feed?) -> Unit, onEdit: (Edit) -> Unit) {
    val mine = apps.mapNotNull { a -> Feed.of(a.pkg)?.let { it to a } }.distinctBy { it.first }.sortedBy { it.second.label }
    if (mine.isEmpty()) {
        InfoNote(Copy.PARTS_NONE)
        return
    }
    SectionLabel(Copy.PARTS_YOUR_APPS)
    CardBox {
        mine.forEachIndexed { i, (feed, app) ->
            if (i > 0) LineDivider()
            val r = Feeds.rules(rules, feed)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(start = 16.dp)) { AppIcon(app.pkg, 32.dp) }
                Row2(Copy.feedName(feed), "${app.label} · ${Copy.feedSummary(r, feed)}", if (r.active) Palette.Accent else Palette.Muted, onClick = { onOpen(feed) }) {
                    Switch(r.blocked, { onEdit(Edit.SetFeed(feed, r.copy(blocked = it))) })
                }
            }
        }
    }
    SectionLabel(Copy.PARTS_TOGETHER)
    CardBox {
        Row2(Copy.feedName(null), Copy.feedSummary(rules.allFeeds, null).replaceFirstChar { it.uppercase() },
            if (rules.allFeeds.active) Palette.Accent else Palette.Muted, onClick = { onOpen(null) }) { Text("›", color = Palette.Dim) }
        LineDivider()
        Row2(Copy.FEED_TIMER, Copy.FEED_TIMER_SUB) { Switch(rules.feedTimer, { onEdit(Edit.SetFeedTimer(it)) }) }
    }
    Spacer(Modifier.height(12.dp))
    InfoNote(Copy.PARTS_HOW)
    Text(Copy.PARTS_NOTE, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
}

private sealed interface FeedPick {
    data object Limit : FeedPick
    data object Allow : FeedPick
    data object Every : FeedPick
    /** A blocked time to change, or a new one if [index] is past the end. */
    data class Times(val index: Int) : FeedPick
}

/** Rules for one feed, or for all feeds together if [feed] is null. */
@Composable
fun FeedScreen(feed: Feed?, back: () -> Unit) {
    val context = LocalContext.current
    val engine = context.engine
    val state = rememberState()
    val now = rememberNow()
    val r = Feeds.rules(state.rules, feed)
    val set: (FeedRules) -> Unit = { context.edit(Edit.SetFeed(feed, it)) }
    var pick by remember { mutableStateOf<FeedPick?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        val used = Feeds.usedMs(state, Time.day(now, engine.env.zone), feed, r.includeStories)
        ScreenTitle(Copy.feedName(feed), if (feed == null) Copy.PARTS_TOGETHER_HELP else if (r.active) Copy.feedToday(used) else Copy.PARTS_SUB, onBack = back)

        val closed = feed?.let { Feeds.check(engine.env, state, it, story = false, message = false, at = now) }
        if (closed != null) {
            CardBox(Modifier.padding(bottom = 12.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text(Copy.FEED_CLOSED_NOW, fontWeight = FontWeight.SemiBold)
                    Text(Copy.feedBlockBody(closed, engine.env.zone) + " " + Copy.FEED_CLOSED_BODY, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton({ CoverActivity.show(context, CoverRequest.Earn(OverrideTarget.FeedPart(feed), Copy.feedName(feed))) },
                        Modifier.padding(top = 8.dp)) { Text(Copy.EARN) }
                }
            }
        }

        CardBox { RuleRow(Copy.FEED_BLOCK, Copy.FEED_BLOCK_SUB, r.blocked, onToggle = { set(r.copy(blocked = it)) }) }
        // A blocked feed never opens, so limits wouldn't do anything.
        if (!r.blocked) {
            SectionLabel(Copy.RULES_TURN_ON_ANY_YOU)
            CardBox {
                RuleRow(Copy.DAILY_TIME_LIMIT, r.dailyLimitMin?.let { "${Copy.minutes(it.toLong())} a day" } ?: Copy.OFF, r.dailyLimitMin != null,
                    onToggle = { set(r.copy(dailyLimitMin = if (it) 15 else null)) }) { pick = FeedPick.Limit }
                LineDivider()
                RuleRow(Copy.FEED_INTERVAL, r.interval?.let { Copy.feedInterval(it) } ?: Copy.OFF, r.interval != null,
                    onToggle = { set(r.copy(interval = if (it) FeedInterval(5, 60) else null)) })
                r.interval?.let { iv ->
                    Row2(Copy.FEED_INTERVAL_ALLOW, Copy.minutes(iv.allowMin.toLong()), Palette.Accent, onClick = { pick = FeedPick.Allow })
                    Row2(Copy.FEED_INTERVAL_EVERY, Copy.minutes(iv.everyMin.toLong()), Palette.Accent, onClick = { pick = FeedPick.Every })
                }
                LineDivider()
                RuleRow(Copy.FEED_TIMES, if (r.blockedTimes.isEmpty()) Copy.OFF else Copy.ruleCount(r.blockedTimes.size), r.blockedTimes.isNotEmpty(),
                    onToggle = { set(r.copy(blockedTimes = if (it) listOf(TimeWindow(22 * 60, 7 * 60)) else emptyList())) })
                r.blockedTimes.forEachIndexed { i, w ->
                    Row2(Copy.span(w.start, w.end), onClick = { pick = FeedPick.Times(i) }) {
                        TextButton({ set(r.copy(blockedTimes = r.blockedTimes - w)) }) { Text(Copy.REMOVE, color = Palette.Muted) }
                    }
                }
                if (r.blockedTimes.isNotEmpty()) {
                    TextButton({ pick = FeedPick.Times(r.blockedTimes.size) }, Modifier.padding(horizontal = 4.dp)) { Text(Copy.FEED_ADD_TIME) }
                }
            }
        }
        val stories = feed?.hasStories != false
        val messages = feed?.hasMessages != false
        if (r.active && (stories || messages)) {
            Spacer(Modifier.height(12.dp))
            CardBox {
                if (stories) RuleRow(Copy.FEED_STORIES, Copy.FEED_STORIES_SUB, r.includeStories, onToggle = { set(r.copy(includeStories = it)) })
                if (stories && messages) LineDivider()
                if (messages) RuleRow(Copy.FEED_MESSAGES, Copy.FEED_MESSAGES_SUB, r.allowMessages, onToggle = { set(r.copy(allowMessages = it)) })
            }
        }
        val mine = state.pending.filter { it.edit.key == Edit.SetFeed(feed, r).key }
        if (mine.isNotEmpty()) { Spacer(Modifier.height(12.dp)); PendingCards(mine) }
        Spacer(Modifier.height(12.dp))
        WaitNote(state)
        Spacer(Modifier.height(24.dp))
    }

    val close = { pick = null }
    when (val p = pick) {
        FeedPick.Limit -> NumberDialog(Copy.DAILY_TIME_LIMIT, r.dailyLimitMin, 5..240, 5, { Copy.minutes(it.toLong()) }, Copy.OFF, close) {
            set(r.copy(dailyLimitMin = it)); close()
        }
        FeedPick.Allow -> NumberDialog(Copy.FEED_INTERVAL_ALLOW, r.interval?.allowMin ?: 5, 1..60, 1, { Copy.minutes(it.toLong()) }, null, close) { n ->
            set(r.copy(interval = r.interval?.copy(allowMin = n!!))); close()
        }
        FeedPick.Every -> NumberDialog(Copy.FEED_INTERVAL_EVERY, r.interval?.everyMin ?: 60, 15..480, 15, { Copy.minutes(it.toLong()) }, null, close) { n ->
            set(r.copy(interval = r.interval?.copy(everyMin = n!!))); close()
        }
        is FeedPick.Times -> {
            val w = r.blockedTimes.getOrNull(p.index) ?: TimeWindow(12 * 60, 13 * 60)
            WindowDialog(Copy.FEED_TIMES, w.start, w.end, close) { s, e ->
                if (s != e) set(r.copy(blockedTimes = (r.blockedTimes.take(p.index) + TimeWindow(s, e) + r.blockedTimes.drop(p.index + 1)).distinct()))
                close()
            }
        }
        null -> {}
    }
}
