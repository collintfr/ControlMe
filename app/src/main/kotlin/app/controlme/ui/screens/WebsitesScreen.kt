package app.controlme.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.controlme.catalog
import app.controlme.core.*
import app.controlme.core.State
import app.controlme.engine
import app.controlme.ui.*
import app.controlme.ui.theme.Palette

/** Your websites, the categories, and which of your browsers ControlMe can read. */
@Composable
fun WebsitesScreen(go: (Route) -> Unit) {
    val context = LocalContext.current
    val inForce = rememberState().rules
    val state = rememberPlanned()
    val now = rememberNow()
    var adding by remember { mutableStateOf(false) }
    val sites = remember(state.rules) { Sites.all(state.rules).filter { Sites.category(it) == null }.sortedBy(Copy::siteName) }
    val browsers = rememberLoaded(emptyList<String>()) { catalog.browsers().sortedBy { catalog.label(it).lowercase() } }

    ScrollingScreen {
        ScreenTitle(Copy.WEBSITES)
        BigButton(Copy.ADD_WEBSITE) { adding = true }
        SectionLabel(Copy.YOUR_WEBSITES)
        if (sites.isEmpty()) Hint(Copy.NO_WEBSITES, Modifier.padding(horizontal = 8.dp))
        else RowsCard { for (key in sites) SiteRow(key, state, inForce, now, go) }
        SectionLabel(Copy.SITE_CATEGORIES)
        RowsCard { for (c in SiteCategory.entries) SiteRow(c.key, state, inForce, now, go) }
        if (browsers.isNotEmpty()) {
            SectionLabel(Copy.YOUR_BROWSERS)
            RowsCard {
                for (b in browsers) {
                    val works = state.browsers[b]?.works
                    val color = when (works) { true -> Palette.Accent; false -> Palette.Bad; null -> Palette.Muted }
                    SettingRow(context.catalog.label(b), Copy.browserStatus(works), color, icon = b)
                }
            }
        }
        WaitingChanges(state) { it is Edit.SetApp && Sites.isSite(it.pkg) || it is Edit.SetSiteExceptions }
        Gap()
        InfoNote(Copy.SITES_NOTE)
    }
    if (adding) AddressDialog(Copy.ADD_WEBSITE.removePrefix("+ "), { adding = false }) { key ->
        // Keep the rules of a website that's already on the list.
        if (key !in Sites.all(state.rules)) context.edit(Edit.SetApp(key, AppRules(Group.Controlled)))
        go(Route.Website(key))
    }
}

@Composable
private fun SiteRow(key: String, state: State, inForce: Rules, now: Long, go: (Route) -> Unit) {
    val r = state.rules.effective(key)
    val used = Usage.appMs(state, Time.day(now, LocalContext.current.engine.env.zone), key)
    val sub = listOfNotNull(
        state.rules.groupOf(key)?.second?.name?.let(Copy::inGroup),
        Copy.siteSummary(r, key in state.rules.appPlans),
        used.takeIf { it >= Time.MINUTE }?.let(Copy::usedToday),
    ).joinToString(" · ")
    Starts(state, { it.key == "app:$key" }) {
        val was = was(inForce.effective(key), r) { Copy.siteSummary(it, false) }
        SettingRow(Copy.siteName(key), sub, if (r.group == Group.Banned) Palette.Bad else Palette.Muted, { go(Route.Website(key)) }, icon = key, was = was) { Chevron() }
    }
}

/** Rules for one website or one category. */
@Composable
fun WebsiteScreen(key: String, go: (Route) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val inForce = rememberState().rules
    val state = rememberPlanned()
    val own = state.rules.app(key)
    val inGroup = state.rules.groupOf(key)
    val category = Sites.category(key)
    val set: (AppRules) -> Unit = { context.edit(Edit.SetApp(key, it)) }
    var picking by remember { mutableStateOf(false) }

    ScrollingScreen {
        ScreenTitle(Copy.siteName(key), Copy.siteSummary(state.rules.effective(key), false), onBack = back)
        Hint(category?.let(Copy::categoryHelp) ?: Copy.siteHelp(Copy.siteName(key)), Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp))
        CardBox(Modifier.padding(bottom = 12.dp), onClick = { picking = true }) {
            SettingRow(Copy.SITE_GROUP, Copy.pickGroup(inGroup?.second?.name)) { Chevron() }
        }
        inGroup?.let { (id, g) ->
            LinkCard(
                Copy.inGroup(g.name), if (own.group == Group.Normal) Copy.siteFollowsGroup(g.name) else Copy.ownRulesReplace(g.name),
                Modifier.padding(bottom = 12.dp),
            ) { go(Route.Group(id)) }
        }
        Starts(state, { it.key == "app:$key" }) {
            SiteRulesEditor(own, canBeNone = category != null || inGroup != null, followsGroup = inGroup != null, now = inForce.app(key), set)
        }
        if (category != null) Starts(state, { it is Edit.SetSiteExceptions && it.category == category }) {
            Exceptions(category, state.rules.siteExceptions[category].orEmpty(), inForce.siteExceptions[category].orEmpty())
        }
        WaitingChanges(state) { it.key == "app:$key" || it is Edit.SetSiteExceptions && it.category == category }
        Gap()
        InfoNote(Copy.SITE_TIME)
        Gap()
        WaitNote()
        if (category == null) TextButton({
            if (inGroup != null) context.moveApp(key, null)
            set(AppRules())
            back()
        }, Modifier.padding(top = 8.dp)) { Text(Copy.REMOVE_WEBSITE, color = Palette.Muted) }
    }
    if (picking) {
        val choices = listOf<String?>(null) + state.rules.groupsByRule().flatMap { it.second }.map { it.first }
        ChoiceDialog(Copy.SITE_GROUP, choices, inGroup?.first, { id -> id?.let { state.rules.groups[it]?.name } ?: Copy.NO_GROUP }, { picking = false }) { id ->
            context.moveApp(key, id)
            // Joining a group means following it. The website had no limits yet, so nothing gets lost.
            if (id != null && own == AppRules(Group.Controlled)) set(AppRules())
            // Leaving a group can't take the website off your list.
            if (id == null && category == null && own.group == Group.Normal) set(AppRules(Group.Controlled))
        }
    }
}

/** Websites that this category's rules leave alone. */
@Composable
private fun Exceptions(c: SiteCategory, sites: Set<String>, now: Set<String>) {
    val context = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    val set: (Set<String>) -> Unit = { context.edit(Edit.SetSiteExceptions(c, it)) }
    SectionLabel(Copy.ALLOWED_WEBSITES)
    RowsCard {
        for (s in sites.sorted()) SettingRow(s, icon = Sites.SITE + s) { TextButton({ set(sites - s) }) { Text(Copy.REMOVE, color = Palette.Muted) } }
        SettingRow(Copy.ADD_WEBSITE, Copy.ALLOWED_WEBSITES_HELP, onClick = { adding = true }, was = was(now, sites) { it.sorted().joinToString().ifEmpty { Copy.NONE } })
    }
    if (adding) AddressDialog(Copy.ADD_WEBSITE.removePrefix("+ "), { adding = false }) { set(sites + it.removePrefix(Sites.SITE)) }
}

/** Asks for a website's address, and gives back its key. */
@Composable
private fun AddressDialog(title: String, onDismiss: () -> Unit, onSet: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val key = Sites.keyFor(text)
    AppDialog(title, onDismiss, Copy.ADD, { key?.let(onSet) }, enabled = key != null) {
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(Copy.WEBSITE_ADDRESS) }, singleLine = true)
        if (text.isNotBlank()) Hint(key?.let { Copy.siteHelp(Copy.siteName(it)) } ?: Copy.NOT_A_WEBSITE, Modifier.padding(top = 8.dp))
    }
}
