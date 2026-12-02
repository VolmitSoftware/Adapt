package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.internal.CueHooks;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.fidelity.field.FieldState;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs named cues on the client thread: a bespoke {@link CueRenderer} when one is registered for the id, else the
 * data definition at {@code assets/<ns>/adapt_fx/cues/<path>.json}. A cue with neither draws nothing.
 */
public final class CueRuntime {
    /** Most cues running at once; older ones keep running and new ones are dropped. */
    public static final int MAX_ACTIVE = 256;
    /** Ticks an attached cue waits for its entity to reach this client before it gives up. */
    public static final int ENTITY_GRACE_TICKS = 40;

    private static final Map<Id, CueRenderer> BESPOKE = new ConcurrentHashMap<>();
    private static final Map<Id, Optional<CueRenderer>> DEFINED = new ConcurrentHashMap<>();
    private static final List<Running> ACTIVE = new ArrayList<>();
    private static final Set<Integer> ANCHORED = new HashSet<>();
    private static final Map<Integer, Shown> FIELDS = new HashMap<>();
    private static final int ANCHOR_SCAN_TICKS = 5;
    private static int anchorScan;

    private CueRuntime() {
    }

    /** Registers a Java renderer for {@code cue}; it wins over a data definition of the same id. */
    public static void register(Id cue, CueRenderer renderer) {
        BESPOKE.put(Objects.requireNonNull(cue, "cue"), Objects.requireNonNull(renderer, "renderer"));
    }

    /** Whether a Java renderer is registered for {@code cue}. */
    public static boolean coded(Id cue) {
        return BESPOKE.containsKey(cue);
    }

    /** Forgets loaded definitions, so the next cue reads them again. */
    public static void reload() {
        DEFINED.clear();
        FieldLooks.reload();
    }

    /** Whether a renderer or a data definition exists for {@code cue}. */
    public static boolean known(Id cue) {
        return renderer(cue) != null;
    }

    static void play(FxFrame.Cue frame) {
        FxCue cue = CueHooks.apply(new FxCue(frame.cue(), frame.args()), frame.skill(), frame.entityId());
        if (cue != null) {
            start(new CueInstance(cue.id(), frame.skill(), frame.at(), frame.entityId(), 0, cue.args()));
        }
    }

    static void attach(FxFrame.CueAttach frame) {
        if (frame.handle() == 0) {
            return;
        }
        end(new FxFrame.CueEnd(frame.handle()));
        FxCue cue = CueHooks.apply(new FxCue(frame.cue(), frame.args()), frame.skill(), frame.entityId());
        if (cue != null) {
            start(new CueInstance(cue.id(), frame.skill(), null, frame.entityId(), frame.handle(), cue.args()));
        }
    }

    static void update(FxFrame.CueUpdate frame) {
        for (Running running : ACTIVE) {
            if (running.instance.handle() == frame.handle()) {
                running.instance.update(frame.args());
            }
        }
    }

    static void end(FxFrame.CueEnd frame) {
        for (Running running : ACTIVE) {
            if (running.instance.handle() == frame.handle()) {
                running.instance.end();
            }
        }
    }

    /** Advances every running cue by one client tick. */
    static void tick() {
        if (!ClientFx.inWorld()) {
            ACTIVE.clear();
            ANCHORED.clear();
            FIELDS.clear();
            LoopSounds.clear();
            return;
        }
        LoopSounds.tick();
        if (++anchorScan >= ANCHOR_SCAN_TICKS) {
            anchorScan = 0;
            anchors();
        }
        fields();
        Iterator<Running> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            Running running = iterator.next();
            running.instance.advance();
            if (!step(running)) {
                iterator.remove();
            }
        }
    }

    /** Starts the synced cue of each effect anchor this client sees, once per anchor, attached to it. */
    private static void anchors() {
        Set<Integer> running = new HashSet<>();
        for (Running active : ACTIVE) {
            if (active.instance.handle() < 0) {
                running.add(active.instance.entityId());
            }
        }
        ANCHORED.retainAll(running);
        ClientFx.anchors((Integer entityId, FxCue cue) -> {
            if (ANCHORED.add(entityId)) {
                start(new CueInstance(cue.id(), null, null, entityId, -1 - entityId, cue.args()));
            }
        });
    }

    /**
     * Runs each field's look while the field stands: started when it appears, given new arguments when it changes and
     * ended when it goes. The look follows the field's host while this client sees it, else the field.
     */
    private static void fields() {
        Set<Integer> present = new HashSet<>();
        ClientFx.fields((int entityId, Id style, FieldState state) -> {
            present.add(entityId);
            Shown shown = FIELDS.get(entityId);
            if (shown != null && shown.state.equals(state)) {
                return;
            }
            Id look = FieldLooks.look(style, state);
            if (shown != null && shown.instance != null && look != null && look.equals(shown.instance.cue())
                    && running(shown.instance)) {
                shown.instance.update(FieldLooks.args(state));
                FIELDS.put(entityId, new Shown(state, shown.instance));
                return;
            }
            if (shown != null && shown.instance != null) {
                shown.instance.end();
            }
            CueInstance instance = null;
            if (look != null) {
                int host = state.args().integer(FieldState.HOST, -1);
                int followed = host >= 0 && ClientFx.entityPosition(host) != null ? host : entityId;
                instance = new CueInstance(look, FieldLooks.skill(look), null, followed, -1 - entityId,
                        FieldLooks.args(state));
                start(instance);
            }
            FIELDS.put(entityId, new Shown(state, instance));
        });
        FIELDS.entrySet().removeIf((Map.Entry<Integer, Shown> entry) -> {
            if (present.contains(entry.getKey())) {
                return false;
            }
            if (entry.getValue().instance != null) {
                entry.getValue().instance.end();
            }
            return true;
        });
    }

    private static boolean running(CueInstance instance) {
        for (Running running : ACTIVE) {
            if (running.instance == instance) {
                return !instance.ended();
            }
        }
        return false;
    }

    private static void start(CueInstance instance) {
        CueRenderer renderer = renderer(instance.cue());
        if (renderer == null || ACTIVE.size() >= MAX_ACTIVE) {
            return;
        }
        Running running = new Running(instance, renderer);
        if (step(running)) {
            ACTIVE.add(running);
        }
    }

    private static boolean step(Running running) {
        CueInstance instance = running.instance;
        if (instance.ended()) {
            return false;
        }
        if (instance.attached() && ClientFx.entityPosition(instance.entityId()) == null) {
            if (running.seen || instance.age() >= ENTITY_GRACE_TICKS) {
                return false;
            }
            return true;
        }
        running.seen = true;
        try {
            return running.renderer.tick(instance);
        } catch (RuntimeException failure) {
            return false;
        }
    }

    private static CueRenderer renderer(Id cue) {
        CueRenderer bespoke = BESPOKE.get(cue);
        if (bespoke != null) {
            return bespoke;
        }
        return DEFINED.computeIfAbsent(cue, CueRuntime::load).orElse(null);
    }

    private static Optional<CueRenderer> load(Id cue) {
        try {
            String json = ClientFx.asset(Id.of(cue.namespace(), "adapt_fx/cues/" + cue.path() + ".json"));
            return json == null ? Optional.empty() : Optional.of(CueDefinition.parse(json));
        } catch (RuntimeException malformed) {
            return Optional.empty();
        }
    }

    private record Shown(FieldState state, CueInstance instance) {
    }

    private static final class Running {
        private final CueInstance instance;
        private final CueRenderer renderer;
        private boolean seen;

        private Running(CueInstance instance, CueRenderer renderer) {
            this.instance = instance;
            this.renderer = renderer;
        }
    }
}
