package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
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
     * ends it.
     */
    public void cue(String name, int lifetime, Drawing drawing) {
        Objects.requireNonNull(drawing, "drawing");
        int ticks = Math.max(1, lifetime);
        CueRuntime.register(Id.adapt(skill + "/" + name), (CueInstance cue) -> {
            CueKit kit = CueKit.of(cue, ticks);
            if (kit != null) {
                drawing.draw(kit);
            }
            return cue.attached() || cue.age() + 1 < ticks;
        });
    }
}
