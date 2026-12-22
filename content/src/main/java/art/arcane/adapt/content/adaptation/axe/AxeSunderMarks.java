package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.attribute.LegacyModifierKey;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Stacking armor shred for Sunder and Sundering Cleave. Each hit adds a stack up to a cap and lowers the target's
 * armor and toughness under the owner's modifier key; the layer fades once no new stack lands for its duration.
 */
public final class AxeSunderMarks {
  private static final int MAX_TRACKED = 8_192;
  private static final long MILLIS_PER_TICK = 50L;
  private final Map<UUID, SunderState> targets = new ConcurrentHashMap<>();
  private final Adaptation<?> owner;
  private final LegacyModifierKey modifierKey;
  private final Consumer<LivingRef> onShred;
  private final Consumer<PlayerRef> onApplied;

  /**
   * {@code onShred} runs on the target's thread once a stack took hold; {@code onApplied} then runs on the attacker's
   * thread while the attacker is online.
   */
  public AxeSunderMarks(Adaptation<?> owner, Id modifierKey, Consumer<LivingRef> onShred, Consumer<PlayerRef> onApplied) {
    this.owner = owner;
    this.modifierKey = LegacyModifierKey.of(modifierKey);
    this.onShred = onShred;
    this.onApplied = onApplied;
  }

  /** Adds a stack on the target, which the attacker must be allowed to damage; returns the stacks it gained. */
  public int apply(PlayerRef attacker, LivingRef target, int maxStacks, double shred, double toughnessRatio,
                   int durationTicks) {
    return apply(attacker, target, maxStacks, shred, toughnessRatio, durationTicks, 1);
  }

  /**
   * Adds {@code added} stacks at once, capped at {@code maxStacks}, rewarded as one application; returns the stacks
   * the target gained, 0 at the cap or when nothing took hold.
   */
  public int apply(PlayerRef attacker, LivingRef target, int maxStacks, double shred, double toughnessRatio,
                   int durationTicks, int added) {
    if (target.uuid().equals(attacker.uuid()) || !owner.canDamageTarget(attacker, target)) {
      return 0;
    }

    UUID targetId = target.uuid();
    SunderState state = targets.get(targetId);
    if (state == null) {
      if (targets.size() >= MAX_TRACKED) {
        return 0;
      }
      state = new SunderState();
      SunderState existing = targets.putIfAbsent(targetId, state);
      if (existing != null) {
        state = existing;
      }
    }

    int stacks;
    int before;
    long generation;
    synchronized (state) {
      before = state.stacks;
      state.stacks = Math.min(state.stacks + added, maxStacks);
      state.generation++;
      stacks = state.stacks;
      generation = state.generation;
    }

    if (!target.hasAttribute(Attributes.ARMOR)) {
      targets.remove(targetId, state);
      return 0;
    }

    modifierKey.setTransient(target, Attributes.ARMOR, -(stacks * shred), AttributeOperation.ADD_VALUE);

    boolean toughness = target.hasAttribute(Attributes.ARMOR_TOUGHNESS);
    double toughnessShred = shred * toughnessRatio;
    if (toughnessShred > 0D && toughness) {
      modifierKey.setTransient(target, Attributes.ARMOR_TOUGHNESS, -(stacks * toughnessShred), AttributeOperation.ADD_VALUE);
    }

    synchronized (state) {
      state.target = target;
      state.armor = true;
      state.toughness = toughness;
    }

    if (!scheduleExpiry(target, state, generation, durationTicks)) {
      return 0;
    }

    int gained = stacks - before;
    onShred.accept(target);
    gouges(attacker, target, state, stacks, gained);

    AdaptApi.scheduler().runEntity(attacker, () -> {
      if (attacker.isOnline()) {
        onApplied.accept(attacker);
      }
    });
    return gained;
  }

  /** Starts the gouges a sundered target carries on its first stack and shows each later gain on them. */
  private void gouges(PlayerRef attacker, LivingRef target, SunderState state, int stacks, int gained) {
    long now = System.currentTimeMillis();
    synchronized (state) {
      if (state.gouges == null || !state.gouges.active()) {
        state.gougesSince = now;
        state.gouges = Fx.attachForClients(owner, target, new FxCue(AxesDeclarations.CUE_SUNDER_GOUGES, gougeArgs(target, stacks, 0)),
            FxKind.FUNCTIONAL, attacker);
      } else if (gained > 0) {
        state.gouges.update(gougeArgs(target, stacks, (int) ((now - state.gougesSince) / MILLIS_PER_TICK)));
      }
    }
  }

  /** The gouges' args: the stacks held, the target's size and the tick of the attach the newest one grew at. */
  static FxArgs gougeArgs(LivingRef target, int stacks, int grew) {
    return FxArgs.builder()
        .integer("stacks", stacks)
        .number("height", target.height())
        .number("width", target.width())
        .integer("grew", grew)
        .build();
  }

  /** The stacks {@code target} holds right now; 0 when it holds none. */
  public int stacks(LivingRef target) {
    SunderState state = targets.get(target.uuid());
    if (state == null) {
      return 0;
    }
    synchronized (state) {
      return state.stacks;
    }
  }

  /**
   * Restarts the decay of the layer on {@code target} so it lasts {@code durationTicks} from now, without adding a
   * stack; false when the target carries none.
   */
  public boolean refresh(LivingRef target, int durationTicks) {
    SunderState state = targets.get(target.uuid());
    if (state == null) {
      return false;
    }
    long generation;
    synchronized (state) {
      if (state.stacks <= 0) {
        return false;
      }
      state.generation++;
      generation = state.generation;
    }
    return scheduleExpiry(target, state, generation, durationTicks);
  }

  /** Lifts the layer from {@code target} at once and forgets its stacks; false when it carried none. */
  public boolean reset(LivingRef target) {
    SunderState state = targets.remove(target.uuid());
    if (state == null) {
      return false;
    }
    boolean armor;
    boolean toughness;
    synchronized (state) {
      state.generation++;
      armor = state.armor;
      toughness = state.toughness;
    }
    endGouges(state);
    removeModifiers(target, armor, toughness);
    return true;
  }

  private boolean scheduleExpiry(LivingRef target, SunderState state, long generation, int durationTicks) {
    UUID targetId = target.uuid();
    boolean scheduled = AdaptApi.scheduler().runEntity(
        target,
        () -> expireOwned(targetId, state, generation),
        durationTicks,
        () -> targets.remove(targetId, state)
    );
    if (!scheduled) {
      expireOwned(targetId, state, generation);
    }
    return scheduled;
  }

  /** Lifts every tracked layer from targets that are still loaded and forgets them all. */
  public void clear() {
    for (SunderState state : targets.values()) {
      LivingRef target;
      boolean armor;
      boolean toughness;
      synchronized (state) {
        target = state.target;
        armor = state.armor;
        toughness = state.toughness;
      }
      endGouges(state);
      if (target == null || !target.isValid()) {
        continue;
      }
      removeModifiers(target, armor, toughness);
    }
    targets.clear();
  }

  private void expireOwned(UUID targetId, SunderState state, long capturedGeneration) {
    LivingRef target;
    boolean armor;
    boolean toughness;
    synchronized (state) {
      if (state.generation != capturedGeneration) {
        return;
      }
      target = state.target;
      armor = state.armor;
      toughness = state.toughness;
    }

    endGouges(state);
    removeModifiers(target, armor, toughness);
    targets.remove(targetId, state);
  }

  private static void endGouges(SunderState state) {
    FxAttach gouges;
    synchronized (state) {
      gouges = state.gouges;
      state.gouges = null;
    }
    if (gouges != null) {
      gouges.end();
    }
  }

  private void removeModifiers(LivingRef target, boolean armor, boolean toughness) {
    if (target == null) {
      return;
    }
    if (armor) {
      modifierKey.remove(target, Attributes.ARMOR);
    }
    if (toughness) {
      modifierKey.remove(target, Attributes.ARMOR_TOUGHNESS);
    }
  }

  private static final class SunderState {
    private int stacks;
    private long generation;
    private LivingRef target;
    private boolean armor;
    private boolean toughness;
    private FxAttach gouges;
    private long gougesSince;
  }
}
