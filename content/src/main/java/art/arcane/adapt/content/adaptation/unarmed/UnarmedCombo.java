package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.Map;
import java.util.UUID;

/** Bare-hand combo stacks shared by Combo Chain and Unbroken Combo. */
public final class UnarmedCombo {
  /** Fist recharge time at attack speed 4, so clicking faster than a full swing counts no extra punches. */
  public static final long CONNECT_GAP_MILLIS = 250L;
  private final Adaptation<?> owner;
  private final Map<UUID, State> combos;

  public UnarmedCombo(Adaptation<?> owner, Map<UUID, State> combos) {
    this.owner = owner;
    this.combos = combos;
  }

  /**
   * Adds a stack, starting over when the last hit is older than {@code windowMillis} plus any extension. Returns the
   * new stack count.
   */
  public int build(PlayerRef p, int maxStacks, long windowMillis, long now) {
    State state = combos.computeIfAbsent(p.uuid(), (UUID id) -> new State());
    if (!state.live(windowMillis, now)) {
      state.stacks = 0;
      state.hits = 0;
    }

    state.lastHitMillis = now;
    state.extensionMillis = 0L;
    state.stacks = Math.min(maxStacks, state.stacks + 1);
    state.hits++;
    show(p, state, maxStacks, windowMillis, false);
    return state.stacks;
  }

  /** Whether {@code target} is inside its hurt immunity, where a punch connects but vanilla fires no damage event. */
  public static boolean immune(LivingRef target) {
    return target.noDamageTicks() > target.maxNoDamageTicks() / 2;
  }

  /**
   * Counts a punch that connected with {@code target} without a damage event, at most once per
   * {@link #CONNECT_GAP_MILLIS} after the last counted hit. Returns the new stack count, or 0 when it came too soon.
   */
  public int connect(PlayerRef p, UUID target, int maxStacks, long windowMillis, long now) {
    State state = combos.get(p.uuid());
    if (state != null && state.live(windowMillis, now) && now - state.lastHitMillis < CONNECT_GAP_MILLIS) {
      return 0;
    }
    int before = stacks(p, windowMillis, now);
    int stacks = build(p, maxStacks, windowMillis, now);
    State counted = combos.get(p.uuid());
    counted.connectTarget = target;
    counted.connectTick = AdaptApi.platform().host().currentTick();
    counted.connectFrom = before;
    return stacks;
  }

  /**
   * The stacks the combo had before {@link #connect} counted this same swing on {@code target} in this tick, so its
   * damage event adds no second stack; -1 when no connect did. Consumes the connect.
   */
  public int connected(PlayerRef p, UUID target) {
    State state = combos.get(p.uuid());
    if (state == null || !target.equals(state.connectTarget)
        || state.connectTick != AdaptApi.platform().host().currentTick()) {
      return -1;
    }
    state.connectTarget = null;
    return state.connectFrom;
  }

  /** Starts a new combo at {@code stacks}, capped at {@code maxStacks}, as one landed hit. Returns the new stack count. */
  public int open(PlayerRef p, int stacks, int maxStacks, long windowMillis, long now) {
    State state = combos.computeIfAbsent(p.uuid(), (UUID id) -> new State());
    state.lastHitMillis = now;
    state.extensionMillis = 0L;
    state.stacks = Math.max(1, Math.min(maxStacks, stacks));
    state.hits = 1;
    show(p, state, maxStacks, windowMillis, false);
    return state.stacks;
  }

  /** Live stacks: 0 when there is no combo or its last hit is older than {@code windowMillis} plus any extension. */
  public int stacks(PlayerRef p, long windowMillis, long now) {
    State state = combos.get(p.uuid());
    return state == null || !state.live(windowMillis, now) ? 0 : state.stacks;
  }

  /** Hits landed in the current combo, past its stack cap too; 0 when there is none. */
  public int hits(PlayerRef p) {
    State state = combos.get(p.uuid());
    return state == null ? 0 : state.hits;
  }

  /** Restarts the window of a live combo without adding a stack. */
  public void hold(PlayerRef p, int maxStacks, long windowMillis, long now) {
    State state = combos.get(p.uuid());
    if (state == null || !state.live(windowMillis, now)) {
      return;
    }
    state.lastHitMillis = now;
    HudStatus.duration(p.uuid(), owner, now, windowMillis + state.extensionMillis, state.stacks, maxStacks);
  }

  /** Restarts the window of a live combo, {@code extensionMillis} longer than usual until the next hit. */
  public void extend(PlayerRef p, int maxStacks, long windowMillis, long extensionMillis, long now) {
    State state = combos.get(p.uuid());
    if (state == null || !state.live(windowMillis, now)) {
      return;
    }
    state.lastHitMillis = now;
    state.extensionMillis = Math.max(0L, extensionMillis);
    HudStatus.duration(p.uuid(), owner, now, windowMillis + state.extensionMillis, state.stacks, maxStacks);
  }

  /** Drops the combo when a swing missed more than {@code graceMillis} after the last hit. */
  public void missed(PlayerRef p, long graceMillis, long now) {
    State state = combos.get(p.uuid());
    if (state != null && now - state.lastHitMillis > graceMillis) {
      drop(p);
    }
  }

  /**
   * A missed swing more than {@code graceMillis} after the last hit costs one stack instead of the combo; further misses
   * within {@code graceMillis} of that cost nothing. The last stack lost ends the combo.
   */
  public void slipped(PlayerRef p, int maxStacks, long windowMillis, long graceMillis, long now) {
    State state = combos.get(p.uuid());
    if (state == null || !state.live(windowMillis, now) || now - state.lastHitMillis <= graceMillis
        || now - state.lastSlipMillis <= graceMillis) {
      return;
    }
    state.stacks--;
    state.lastSlipMillis = now;
    show(p, state, maxStacks, windowMillis, true);
    if (state.stacks <= 0) {
      drop(p);
    }
  }

  /** The count on the native glyph; on a vanilla client, a line above the hotbar. */
  private void show(PlayerRef p, State state, int maxStacks, long windowMillis, boolean lost) {
    if (HudStatus.duration(p.uuid(), owner, state.lastHitMillis, windowMillis + state.extensionMillis, state.stacks, maxStacks)) {
      return;
    }
    Text line = Text.key(lost ? "adapt.unarmed.combo_chain.hud_lost" : "adapt.unarmed.combo_chain.hud")
        .with("stacks", state.stacks).with("max", maxStacks);
    HudStatus.show(p, owner, Text.literal((lost ? TextFormat.RED : TextFormat.WHITE) + line.resolve(p)));
  }

  /** Ends the combo without the broken-combo effect, so the next hit starts a new one. */
  public void spend(PlayerRef p) {
    if (combos.remove(p.uuid()) != null) {
      HudStatus.clear(p.uuid(), owner, HudGlyph.DURATION);
    }
  }

  public void drop(PlayerRef p) {
    State state = combos.remove(p.uuid());
    if (state != null) {
      HudStatus.clear(p.uuid(), owner, HudGlyph.DURATION);
    }
    if (state == null || state.stacks < 3) {
      return;
    }

    UnarmedComboChain.brokenFx(owner, p, p.location().add(0, 1, 0));
  }

  public static final class State {
    private int stacks;
    private int hits;
    private long lastHitMillis;
    private long extensionMillis;
    private long lastSlipMillis;
    private UUID connectTarget;
    private long connectTick;
    private int connectFrom;

    private boolean live(long windowMillis, long now) {
      return now - lastHitMillis <= windowMillis + extensionMillis;
    }
  }
}
