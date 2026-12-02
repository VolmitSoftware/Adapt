package art.arcane.adapt.client.fx;

/** Draws one named cue tick by tick; a bespoke renderer replaces the cue's data definition for its id. */
public interface CueRenderer {
    /** One client tick of a running cue; false ends it. */
    boolean tick(CueInstance cue);
}
