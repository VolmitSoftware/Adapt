package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Chronos leading Ranged, second ability: while Pocket Watch slows your fall your bow draws faster, so a partly drawn
 * shot leaves with the strength of a longer draw, up to a full one.
 */
public final class HangingDraw extends PairAbility<HangingDraw.Config> {
  public HangingDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fasterByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || e.force() >= 1F
        || getActiveLevel(player) <= 0 || !WatchKit.drifting(player)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent e = context(EntityShootBowEvent.class);
    if (e == null || e.force() <= 0F) {
      return Outcome.MISSED;
    }
    double scale = Math.min(1D + byLevel(getConfig().fasterByLevel, use.level()), 1D / e.force());
    if (scale <= 1D) {
      return Outcome.MISSED;
    }
    EntityRef arrow = e.projectile();
    arrow.setVelocity(arrow.velocity().multiply(scale));
    fx(use.player().location().add(0D, 1D, 0D), FxPriority.TRAIL, FxKind.AESTHETIC, use.player())
        .particle(Particles.END_ROD, 3, 0.1D, 0.1D, 0.1D, 0.02D, 0D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("While Pocket Watch slows your fall, your bow draws faster.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much faster the bow draws at levels 1, 2 and 3.", impact = "Higher values give fuller shots from short draws.")
    double[] fasterByLevel = {0.25D, 0.4D, 0.6D};
  }
}
