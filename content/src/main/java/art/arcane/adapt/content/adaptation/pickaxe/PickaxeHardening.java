package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

/** Mining stacks that expire unless renewed; every full set of stacks adds one tier of resistance. */
public final class PickaxeHardening {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final long MILLIS_PER_TICK = 50L;
  /** The Resistance each player last got from hardening: other grants of the same effect are not stone skin. */
  private static final Map<UUID, Granted> GRANTED = new ConcurrentHashMap<>();

  private final Adaptation<?> owner;
  public final Map<UUID, StackState> stacks;

  public PickaxeHardening(Adaptation<?> owner, Map<UUID, StackState> stacks) {
    this.owner = owner;
    this.stacks = stacks;
  }

  /**
   * A break that neither hardens nor repairs: a placed block, or an extra block a vein or a bore broke. Only the swung,
   * natural block counts.
   */
  public static boolean ignores(PlayerRef player, BlockRef block) {
    return BonusBreaks.isActive(player) || VEIN_MINED.get(block) || Mutations.farmed(block);
  }

  /** Adds a stack and applies the resulting resistance tier; returns the stacks before and after. */
  public Step harden(PlayerRef p, int tierCap, int blocksPerStack, long stackDurationMs, int effectDurationTicks) {
    long now = System.currentTimeMillis();
    UUID id = p.uuid();
    StackState state = stacks.get(id);
    int current = state == null || now > state.expiresAt() ? 0 : state.stacks();
    int perStack = Math.max(1, blocksPerStack);
    int maxStacks = tierCap * perStack;
    int next = Math.min(current + 1, maxStacks);
    stacks.put(id, new StackState(next, now + stackDurationMs));
    HudStatus.duration(id, owner, now, stackDurationMs, next, maxStacks);

    int tier = Math.min(next / perStack, tierCap);
    int prevTier = Math.min(current / perStack, tierCap);
    Step step = new Step(current, next, prevTier, tier, tierCap);
    if (tier <= 0) {
      return step;
    }

    resist(p, tier, effectDurationTicks);
    AxeFidelity.layer(p, PickaxesDeclarations.LAYER_STONE_PLATES, tier, effectDurationTicks);
    return step;
  }

  /** The player's live stacks from this source; 0 once they expired. */
  public int stacks(PlayerRef p) {
    StackState state = stacks.get(p.uuid());
    return state == null || System.currentTimeMillis() > state.expiresAt() ? 0 : state.stacks();
  }

  /**
   * The Stone Skin tier, 0 to 4, the player holds while this source has live stacks: the level of the hidden Resistance
   * hardening last granted, while that grant lasts.
   */
  public int tier(PlayerRef p) {
    if (stacks(p) <= 0) {
      return 0;
    }
    Granted granted = GRANTED.get(p.uuid());
    return granted == null || System.currentTimeMillis() > granted.expiresAt() ? 0 : granted.amplifier() + 1;
  }

  /** Drops this source's stacks for the player. */
  public void clear(PlayerRef p) {
    stacks.remove(p.uuid());
  }

  /** Takes off the Resistance and Stone Skin effect hardening granted; Resistance from anything else stays. */
  public static void unresist(PlayerRef p) {
    Granted granted = GRANTED.remove(p.uuid());
    if (granted == null) {
      return;
    }
    EffectInstance resistance = p.effect(RESISTANCE);
    if (resistance != null && resistance.amplifier() == granted.amplifier() && !resistance.isInfinite()) {
      p.removeEffect(RESISTANCE);
    }
    if (Declarations.registered()) {
      p.removeEffect(AdaptIds.Effects.STONE_SKIN);
    }
  }

  /** Grants the hidden Resistance of {@code tier} that hardening keeps, and records it as hardening's own. */
  public static void resist(PlayerRef p, int tier, int effectDurationTicks) {
    if (Declarations.registered()) {
      p.addEffect(EffectInstance.of(RESISTANCE, effectDurationTicks, tier - 1).withIcon(false));
      p.addEffect(EffectInstance.of(AdaptIds.Effects.STONE_SKIN, effectDurationTicks, tier - 1));
    } else {
      p.addEffect(EffectInstance.of(RESISTANCE, effectDurationTicks, tier - 1));
    }
    GRANTED.put(p.uuid(), new Granted(tier - 1, System.currentTimeMillis() + effectDurationTicks * MILLIS_PER_TICK));
  }

  /** The player's Resistance is the one hardening granted: same level, and hardening's grant has not run out. */
  public static boolean hardened(PlayerRef p, EffectInstance resistance) {
    Granted granted = GRANTED.get(p.uuid());
    if (granted == null) {
      return false;
    }
    if (System.currentTimeMillis() > granted.expiresAt()) {
      GRANTED.remove(p.uuid(), granted);
      return false;
    }
    return resistance != null && RESISTANCE.equals(resistance.type()) && resistance.amplifier() == granted.amplifier();
  }

  public record Step(int previous, int stacks, int previousTier, int tier, int tierCap) {
    public boolean gained() {
      return stacks > previous;
    }

    public boolean rose() {
      return tier > previousTier;
    }

    public boolean reachedCap() {
      return previousTier < tierCap && tier >= tierCap;
    }
  }

  public record StackState(int stacks, long expiresAt) {
  }

  private record Granted(int amplifier, long expiresAt) {
  }
}
