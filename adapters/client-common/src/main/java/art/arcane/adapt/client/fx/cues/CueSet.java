package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRenderer;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.platform.value.Id;

import java.util.Objects;

/** Registers one skill's coded cues as {@code adapt:<skill>/<name>}. */
public final class CueSet {
    private final String skill;

    public CueSet(String skill) {
        this.skill = Objects.requireNonNull(skill, "skill");
    }

    /** Draws one tick of a cue. */
    @FunctionalInterface
    public interface Drawing {
        void draw(CueKit kit);
    }

    public String skill() {
        return skill;
    }

    /**
     * Registers {@code adapt:<skill>/<name>}: a one-shot cue runs {@code lifetime} ticks, an attached one until the server
     * ends it. When it stops, the surfaces of its last tick fade out over {@link CueRuntime#RELEASE_TICKS}.
     */
    public void cue(String name, int lifetime, Drawing drawing) {
        register(name, lifetime, false, drawing);
    }

    /**
     * As {@link #cue}, but a one-shot run stops on its last tick instead of fading; for a flash that is already gone by
     * then, such as an impact under 4 ticks.
     */
    public void hard(String name, int lifetime, Drawing drawing) {
        cue(name, lifetime, drawing);
        CueRuntime.endsHard(Id.adapt(skill + "/" + name));
    }

    /** As {@link #cue}, running for the {@code ticks} argument when the server sends one. */
    public void timed(String name, int lifetime, Drawing drawing) {
        register(name, lifetime, true, drawing);
    }

    private void register(String name, int lifetime, boolean timed, Drawing drawing) {
        CueRuntime.register(Id.adapt(skill + "/" + name), new Coded(Math.max(1, lifetime), timed, drawing));
    }

    /**
     * The renderer of a cue registered here: its drawing runs once per tick for {@code lifetime} ticks, or for the
     * {@code ticks} argument of a timed cue.
     */
    public record Coded(int lifetime, boolean timed, Drawing drawing) implements CueRenderer {
        public Coded {
            Objects.requireNonNull(drawing, "drawing");
        }

        /** The ticks a one-shot run of this cue lasts with these arguments. */
        public int ticks(FxArgs args) {
            return timed ? Math.max(1, args.integer("ticks", lifetime)) : lifetime;
        }

        @Override
        public boolean tick(CueInstance cue) {
            int ticks = ticks(cue.args());
            CueKit kit = CueKit.of(cue, ticks);
            if (kit != null) {
                drawing.draw(kit);
            }
            return cue.attached() || cue.age() + 1 < ticks;
        }
    }
}
