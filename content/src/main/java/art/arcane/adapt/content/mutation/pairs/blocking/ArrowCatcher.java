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
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Blocking leading Crafting, second ability: arrows your raised shield stops drop into your inventory instead of breaking. */
public final class ArrowCatcher extends ShieldAbility<ArrowCatcher.Config> {
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));

  public ArrowCatcher(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"), Hook.BLOCK);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().keepChanceByLevel, level), 0), 1);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (hit.damager() instanceof ProjectileRef shot && ARROWS.contains(shot.type()) && CaughtArrows.catchable(shot)
        && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().keepChanceByLevel, getActiveLevel(defender))) {
      fire(defender, attacker, null, Mutations.farmed(defender, attacker), shot);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef shot = context(ProjectileRef.class);
    if (shot == null || !shot.isValid()) {
      return Outcome.MISSED;
    }
    ItemRef caught = CaughtArrows.item(shot);
    Loc at = shot.location();
    shot.remove();
    CaughtArrows.give(use.player(), caught, at);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Arrows your raised shield stops are kept: they drop into your inventory instead of breaking.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a blocked arrow is kept at levels 1, 2 and 3.", impact = "Higher values keep more arrows.")
    double[] keepChanceByLevel = {1D / 3D, 0.5D, 1D};
  }
}
