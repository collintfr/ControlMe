package app.controlme.engine

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.controlme.core.ClockReading
import app.controlme.core.Effect
import app.controlme.core.Env
import app.controlme.core.Event
import app.controlme.core.PhoneClock
import app.controlme.core.State
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The shell's one owner of [State]. Events go in through [send], one at a time. Each event runs
 * through the pure core, the new state is saved, and the effects go out to [effects].
 */
class Engine(
    private val store: StateStore,
    private val envSource: () -> Env,
    private val scope: CoroutineScope,
    private val readClock: () -> ClockReading = { System.currentTimeMillis().let { ClockReading(it, it, 0) } },
) {
    private val _state = MutableStateFlow(store.load())
    val state: StateFlow<State> = _state

    private val _effects = MutableSharedFlow<Effect>(extraBufferCapacity = 64)
    val effects: SharedFlow<Effect> = _effects

    @Volatile private var phone: Env = envSource()
    /** What the core needs to know about the phone, in the time zone ControlMe uses. */
    val env: Env get() = PhoneClock.env(phone, _state.value)

    private val inbox = Channel<Pair<(Long) -> Event, ClockReading>>(Channel.UNLIMITED)
    private var lastSave = 0L

    init {
        scope.launch {
            for ((make, clock) in inbox) {
                val before = _state.value
                lateinit var e: Event
                val d = PhoneClock.step(phone, before, clock) { at -> make(at).also { e = it } }
                _state.value = d.state
                val clockMoved = d.state.clockAhead != before.clockAhead || d.state.zone != before.zone || d.state.newZoneAt != before.newZoneAt
                // These come often; save them at most every 30 seconds. Save everything else right away.
                if (clockMoved || (e !is Event.Tick && e !is Event.FeedSeen && e !is Event.SiteSeen) || clock.upMs - lastSave > 30_000L) {
                    store.save(d.state)
                    lastSave = clock.upMs
                }
                d.effects.forEach { _effects.emit(it) }
            }
        }
    }

    /** Sends an event that happens now. [make] gets ControlMe's time. It runs later, so give it values that don't change. */
    fun send(make: (Long) -> Event) { inbox.trySend(make to readClock()) }

    /** Tests only: start from a prepared state. */
    @VisibleForTesting
    fun replaceState(s: State) { _state.value = s; store.save(s) }

    fun refreshEnv() { phone = envSource() }

    /** ControlMe's time. It can differ from the phone's clock. See [PhoneClock]. */
    fun time(): Long = PhoneClock.time(_state.value, readClock().at)

    companion object {
        @OptIn(ExperimentalCoroutinesApi::class)
        fun create(context: Context, catalog: AppCatalog): Engine {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
            val engine = Engine(StateStore(context.filesDir), catalog::env, scope, readClock = PhoneTime(context)::read)
            EffectRunner(context.applicationContext, engine, catalog).start(CoroutineScope(SupervisorJob() + Dispatchers.Main))
            return engine
        }
    }
}
