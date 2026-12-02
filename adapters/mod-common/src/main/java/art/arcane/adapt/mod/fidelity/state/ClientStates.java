package art.arcane.adapt.mod.fidelity.state;

import art.arcane.adapt.platform.value.Id;

/** Kinds and arg names of {@code FxFrame.ClientState}, shared by the server ports and the client. */
public final class ClientStates {
    public static final Id GUARD_WINDOW = Id.adapt("client/guard_window");
    public static final Id ATTACK_CHARGE = Id.adapt("client/attack_charge");
    public static final Id FREEZE_EFFECTS = Id.adapt("client/freeze_effects");
    public static final Id KEEP_SPRINT = Id.adapt("client/keep_sprint");
    public static final Id SWING_SPEED = Id.adapt("client/swing_speed");
    public static final Id OFFHAND_ATTACKS = Id.adapt("client/offhand_attacks");
    public static final Id HURT_TILT = Id.adapt("client/hurt_tilt");
    public static final Id SOUND_PITCH = Id.adapt("client/sound_pitch");
    public static final Id USE_TIME = Id.adapt("client/use_time");
    public static final Id USE_TIME_CLEAR = Id.adapt("client/use_time_clear");
    public static final Id ANVIL_COST = Id.adapt("client/anvil_cost");
    /** Swing speed of another entity the viewer sees, by its network id. */
    public static final Id ENTITY_SWING = Id.adapt("client/entity_swing");

    public static final String TICKS = "ticks";
    public static final String FACTOR = "factor";
    public static final String CHARGE = "charge";
    public static final String ITEM = "item";
    public static final String VANILLA = "vanilla";
    public static final String REDUCED = "reduced";
    public static final String ENTITY = "entity";

    private ClientStates() {
    }

    /** The window kind of a use-time factor for {@code item}, or for any item when null. */
    public static Id useKind(Id item) {
        return item == null ? USE_TIME : Id.adapt(USE_TIME.path() + "/" + item.namespace() + "/" + item.path());
    }
}
