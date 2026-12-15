package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.internal.CueHooks;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.mod.fidelity.field.FieldState;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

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
 * data definition at {@code assets/<ns>/adapt_fx/cues/<path>.json}. A cue with neither draws nothing. An attached cue,
 * and a one-shot cue registered with {@link #releases}, does not vanish when it stops: the surfaces of its last tick
 * fade and draw in over {@link #RELEASE_TICKS}, following its entity.
 */
public final class CueRuntime {
    /** Most cues running at once; older ones keep running and new ones are dropped. */
    public static final int MAX_ACTIVE = 256;
    /** Ticks an attached cue waits for its entity to reach this client before it gives up. */
    public static final int ENTITY_GRACE_TICKS = 40;
    /** Ticks the surfaces of a stopped cue take to fade out. */
    public static final int RELEASE_TICKS = 6;

    private static final Map<Id, CueRenderer> BESPOKE = new ConcurrentHashMap<>();
    private static final Map<Id, Optional<CueRenderer>> DEFINED = new ConcurrentHashMap<>();
    private static final Set<Id> RELEASED = ConcurrentHashMap.newKeySet();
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

    /** Has the one-shot {@code cue} fade out its last surfaces when its lifetime ends, as attached cues always do. */
    public static void releases(Id cue) {
        RELEASED.add(Objects.requireNonNull(cue, "cue"));
    }

    /** Whether a Java renderer is registered for {@code cue}. */
    public static boolean coded(Id cue) {
        return BESPOKE.containsKey(cue);
    }

    /** Renderers can read a pose directly from an attachment, including its exact end tick. */
    public static boolean attached(int entityId, Id cue) {
        for (Running running : ACTIVE) {
            CueInstance instance = running.instance;
            if (instance.entityId() == entityId && instance.attached() && instance.cue().equals(cue)
                    && !instance.ended() && !instance.releasing()) {
                return true;
            }
        }
        return false;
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
        if (instance.releasing()) {
            return fade(instance);
        }
        if (instance.ended()) {
            return release(instance, false);
        }
        if (instance.attached() && ClientFx.entityPosition(instance.entityId()) == null) {
            if (running.seen) {
                return release(instance, false);
            }
            return instance.age() < ENTITY_GRACE_TICKS;
        }
        running.seen = true;
        try {
            return running.renderer.tick(instance) || release(instance, true);
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /** Starts the fade of a cue that stopped; one that drew this tick shows its first faded frame on the next. */
    private static boolean release(CueInstance instance, boolean drewNow) {
        if (!(instance.attached() || RELEASED.contains(instance.cue())) || instance.lastDrawn().isEmpty()) {
            return false;
        }
        instance.release();
        return drewNow || fade(instance);
    }

    /** One tick of a fade; a surface another cue already showed this tick is left to it. */
    private static boolean fade(CueInstance instance) {
        int step = instance.releaseStep();
        if (step >= RELEASE_TICKS - 1) {
            return false;
        }
        double share = 1.0D - releaseCurve((step + 1.0D) / (RELEASE_TICKS - 1.0D));
        Vec3 drift = instance.drift();
        for (Map.Entry<Object, WorldMeshes.Mesh> surface : instance.lastDrawn().entrySet()) {
            if (!WorldMeshes.showing(surface.getKey())) {
                WorldMeshes.show(surface.getKey(), surface.getValue().released(share, drift));
            }
        }
        return true;
    }

    /** How far through its fade a stopped cue is, 0 to 1: quick to start, settling at the end. */
    static double releaseCurve(double share) {
        double t = Math.max(0.0D, Math.min(1.0D, share));
        return 1.0D - (1.0D - t) * (1.0D - t);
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
