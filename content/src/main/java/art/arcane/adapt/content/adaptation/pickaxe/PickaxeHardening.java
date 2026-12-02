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

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

/** Mining stacks that expire unless renewed; every full set of stacks adds one tier of resistance. */
public final class PickaxeHardening {
  private static final Id RESISTANCE = Id.minecraft("resistance");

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

    if (Declarations.registered()) {
      p.addEffect(EffectInstance.of(RESISTANCE, effectDurationTicks, tier - 1).withParticles(false).withIcon(false));
      p.addEffect(EffectInstance.of(AdaptIds.Effects.STONE_SKIN, effectDurationTicks, tier - 1).withParticles(false));
    } else {
      p.addEffect(EffectInstance.of(RESISTANCE, effectDurationTicks, tier - 1).withParticles(false));
    }
    AxeFidelity.layer(p, PickaxesDeclarations.LAYER_STONE_PLATES, tier, effectDurationTicks);
    return step;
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
}
