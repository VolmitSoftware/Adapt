package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Blocking leading Architect, third ability: standing by a wall of placed blocks, you hold more counter stacks, and a
 * blocked shot gives two stacks instead of one.
 */
public final class RampartCounter extends ShieldAbility<RampartCounter.Config> {
  public RampartCounter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_bricks"), Hook.COUNTER, Hook.BLOCK);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraStacksByLevel, level), 0), 1);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (besideWall(defender)) {
      fire(defender, attacker, null, false, hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    PlayerRef p = use.player();
    if (hit == null) {
      return Outcome.MISSED;
    }
    int cap = Guard.MAX_STACKS + byLevel(getConfig().extraStacksByLevel, use.level());
    int held = Guard.stacks(p);
    int extra = (hit.damager() instanceof ProjectileRef ? 1 : 0) + (held >= Guard.MAX_STACKS ? 1 : 0);
    if (extra <= 0 || held >= cap) {
      return Outcome.MISSED;
    }
    Guard.add(p, extra, cap);
    return Outcome.INSTANT;
  }

  private boolean besideWall(PlayerRef p) {
    Loc at = p.location();
    int reach = getConfig().wallReach;
    int placed = 0;
    for (int x = -reach; x <= reach; x++) {
      for (int z = -reach; z <= reach; z++) {
        for (int y = 0; y <= 2; y++) {
          BlockRef block = p.world().blockAt(at.blockX() + x, at.blockY() + y, at.blockZ() + z);
          if (!block.type().isAir() && Mutations.farmed(block) && ++placed >= getConfig().wallBlocks) {
            return true;
          }
        }
      }
    }
    return false;
  }

  @ConfigDescription("Beside a wall of placed blocks you hold more counter stacks, and blocked shots give two.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra counter stacks you can hold beside a wall at levels 1, 2 and 3.", impact = "Higher values let counters build bigger.")
    int[] extraStacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks from you a placed block counts toward the wall.", impact = "Higher values count blocks farther away.")
    int wallReach = 2;
    @ConfigDoc(value = "Placed blocks within reach that make a wall.", impact = "Higher values need a bigger wall.")
    int wallBlocks = 3;
  }
}
