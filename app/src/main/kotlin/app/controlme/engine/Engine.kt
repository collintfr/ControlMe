package app.controlme.engine

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.VisibleForTesting
import app.controlme.core.ClockReading
import app.controlme.core.Core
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
    private val now: () -> Long = System::currentTimeMillis,
    /** Reads the clock, and how long the phone has been on. */
    private val readClock: () -> ClockReading = { now().let { ClockReading(it, it, 0) } },
) {
    private val _state = MutableStateFlow(store.load())
    val state: StateFlow<State> = _state

    private val _effects = MutableSharedFlow<Effect>(extraBufferCapacity = 64)
    val effects: SharedFlow<Effect> = _effects

    @Volatile var env: Env = envSource()
        private set

    private val inbox = Channel<Pair<Event, ClockReading>>(Channel.UNLIMITED)
    private var lastSave = 0L

    init {
        scope.launch {
            for ((e, clock) in inbox) {
                val s = PhoneClock.follow(_state.value, clock)
                val clockMoved = s.copy(clock = null) != _state.value.copy(clock = null)
                val d = Core.step(env, s, e)
                _state.value = d.state
                // These come often; save them at most every 30 seconds. Save everything else right away.
                if (clockMoved || (e !is Event.Tick && e !is Event.FeedSeen && e !is Event.SiteSeen) || now() - lastSave > 30_000L) {
                    store.save(d.state)
                    lastSave = now()
                }
                d.effects.forEach { _effects.emit(it) }
            }
        }
    }

    /** Sends an event that happens now. */
    fun send(make: (Long) -> Event) { readClock().let { inbox.trySend(make(it.at) to it) } }

    /** Tests only: start from a prepared state. */
    @VisibleForTesting
    fun replaceState(s: State) { _state.value = s; store.save(s) }

    fun refreshEnv() { env = envSource() }

    fun time(): Long = now()

    companion object {
        @OptIn(ExperimentalCoroutinesApi::class)
        fun create(context: Context, catalog: AppCatalog): Engine {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
            val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
            val engine = Engine(StateStore(context.filesDir), catalog::env, scope, readClock = {
                ClockReading(System.currentTimeMillis(), SystemClock.elapsedRealtime(), boot)
            })
            EffectRunner(context.applicationContext, engine, catalog).start(CoroutineScope(SupervisorJob() + Dispatchers.Main))
            return engine
        }
    }
}
