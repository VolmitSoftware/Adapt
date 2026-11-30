package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

/** Architect leading Axes, second ability: a log thrown with Brickbat lands like an axe blow, adding damage. */
public final class LogToss extends PairAbility<LogToss.Config> {
  private final BrickbatHits hits = new BrickbatHits();

  public LogToss(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    BrickbatHits.Throw hit = BrickbatHits.of(e);
    if (hit != null && hit.target() != null && ItemKinds.isLog(hit.block()) && getActiveLevel(hit.thrower()) > 0) {
      hits.expect(hit);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    BrickbatHits.Throw hit = hits.landing(e);
    if (hit != null) {
      fire(hit.thrower(), hit.target(), hit.impact(), false, e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    hits.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + byLevel(getConfig().damageByLevel, use.level()));
    fx(e.entity().location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
        .burst(Particles.CRIT, 6, 0.3D)
        .sound(Sounds.BLOCK_WOOD_BREAK, 0.8F, 0.7F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A log thrown with Brickbat hits like an axe blow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage a thrown log adds at levels 1, 2 and 3.", impact = "Higher values make log throws hit harder.")
    double[] damageByLevel = {1D, 2D, 3D};
  }
}
