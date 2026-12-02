package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Objects;

/** One running cue: where it is, its arguments and how many ticks it has run. */
public final class CueInstance {
    private final Id cue;
    private final Id skill;
    private final Vec3 at;
    private final int entityId;
    private final int handle;
    private FxArgs args;
    private int age;
    private Vec3 lastAnchor;
    private boolean ended;

    CueInstance(Id cue, Id skill, Vec3 at, int entityId, int handle, FxArgs args) {
        this.cue = Objects.requireNonNull(cue, "cue");
        this.skill = skill;
        this.at = at;
        this.entityId = entityId;
        this.handle = handle;
        this.args = args == null ? FxArgs.EMPTY : args;
        this.lastAnchor = at;
    }

    public Id cue() {
        return cue;
    }

    /** The skill whose palette colours the cue, or null. */
    public Id skill() {
        return skill;
    }

    public FxArgs args() {
        return args;
    }

    /** Client ticks since the cue started; 0 on its first tick. */
    public int age() {
        return age;
    }

    /** The followed entity's network id, or {@link FxFrame#NO_ENTITY}. */
    public int entityId() {
        return entityId;
    }

    /** True for a cue started by {@link FxFrame.CueAttach}, which runs until the server ends it. */
    public boolean attached() {
        return handle != 0;
    }

    /** Where the cue draws now: on its entity while the client has it, else where it started or last saw the entity. */
    public Vec3 anchor() {
        if (entityId != FxFrame.NO_ENTITY) {
            Vec3 position = ClientFx.entityPosition(entityId);
            if (position != null) {
                lastAnchor = position;
            }
        }
        return lastAnchor;
    }

    int handle() {
        return handle;
    }

    void update(FxArgs updated) {
        args = updated == null ? FxArgs.EMPTY : updated;
    }

    void end() {
        ended = true;
    }

    boolean ended() {
        return ended;
    }

    void advance() {
        age++;
    }
}
