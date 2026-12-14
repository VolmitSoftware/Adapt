package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;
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
    private final Map<Object, WorldMeshes.Mesh> drawn = new LinkedHashMap<>();
    private int drawnAge = -1;
    private Vec3 drawnAnchor;
    private int released = -1;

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

    /** Notes a surface this cue showed on its current tick, so it can fade out once the cue stops drawing. */
    void drawn(Object key, WorldMeshes.Mesh mesh) {
        if (drawnAge != age) {
            drawn.clear();
            drawnAge = age;
            drawnAnchor = lastAnchor;
        }
        drawn.put(key, mesh);
    }

    /** The surfaces of its last drawn tick, when that was this tick or the one before; kept through a release. */
    Map<Object, WorldMeshes.Mesh> lastDrawn() {
        return released >= 0 || drawnAge >= age - 1 ? drawn : Map.of();
    }

    /** How far the anchor has moved since the last drawn tick. */
    Vec3 drift() {
        Vec3 now = anchor();
        return now == null || drawnAnchor == null ? Vec3.ZERO : now.subtract(drawnAnchor);
    }

    boolean releasing() {
        return released >= 0;
    }

    void release() {
        if (released < 0) {
            released = 0;
        }
    }

    /** The release tick this call shows, counting from 0. */
    int releaseStep() {
        return released++;
    }
}
