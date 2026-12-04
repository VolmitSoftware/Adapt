package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** Excavation leading Enchanting, second ability: Clod Hurler's clods hit harder for each Efficiency level on the shovel. */
public final class EnchantedClods extends PairAbility<EnchantedClods.Config> {
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private final Clods.Pending pending = new Clods.Pending();

  public EnchantedClods(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerLevelByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit == null || getActiveLevel(hit.owner()) <= 0) {
      return;
    }
    int efficiency = hit.owner().inventory().mainHand().enchantmentLevel(EFFICIENCY);
    if (efficiency > 0) {
      pending.mark(hit, efficiency);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    double efficiency = pending.take(e);
    if (!Double.isNaN(efficiency) && e.damager() instanceof PlayerRef owner) {
      fire(owner, null, e.entity().location(), false, new Boost(e, (int) efficiency));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pending.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Boost boost = context(Boost.class);
    if (boost == null || boost.efficiency() <= 0) {
      return Outcome.MISSED;
    }
    EntityDamageByEntityEvent e = boost.event();
    e.setDamage(e.damage() + (boost.efficiency() * byLevel(getConfig().damagePerLevelByLevel, use.level())));
    cue(e.entity().location().add(0D, 1D, 0D), new FxCue(Id.adapt("excavation/enchant_clod"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter
            .particle(Particles.ENCHANT, 8, 0, 0.3D, 0, 0.3D, 0.2D));
    return Outcome.INSTANT;
  }

  private record Boost(EntityDamageByEntityEvent event, int efficiency) {
  }

  @ConfigDescription("Clod Hurler's clods hit harder for each Efficiency level on your shovel.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage added per Efficiency level on the shovel at levels 1, 2 and 3.", impact = "Higher values make enchanted shovels throw harder clods.")
    double[] damagePerLevelByLevel = {0.5D, 0.75D, 1D};
  }
}
