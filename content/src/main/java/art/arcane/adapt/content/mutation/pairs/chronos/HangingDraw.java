package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * Chronos leading Ranged, second ability: while you fall or drift with Pocket Watch your bow draws faster, so a partly drawn
 * shot leaves with the strength of a longer draw, up to a full one.
 */
public final class HangingDraw extends PairAbility<HangingDraw.Config> {
  private static final Id CUE = Id.adapt("chronos/hanging_draw");
  /** How long a draw begun in the drift stays fast; an unhurried full draw takes 20 ticks. */
  private static final int DRAW_TICKS = 40;

  public HangingDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fasterByLevel, level), 0), 1);
  }

  /**
   * A draw begun while drifting runs faster on the client and the server alike, so the pull and the shot's strength
   * match; without that the arrow is sped up when it leaves instead.
   */
  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef item = e.item();
    if (!e.startsItemUse() || !ShotFilter.launcher(getConfig().launchers, item)
        || !UseTimePort.current().available()) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0 && airborne(player)) {
      UseTimePort.current().scale(player, item.type(), 1D + byLevel(getConfig().fasterByLevel, level), DRAW_TICKS);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || e.force() >= 1F
        || !ShotFilter.launcher(getConfig().launchers, e.bow())
        || getActiveLevel(player) <= 0 || !airborne(player)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  private static boolean airborne(PlayerRef player) {
    return WatchKit.drifting(player) || (!player.isOnGround() && !player.isFlying() && !player.isGliding()
        && !player.isInWater() && !player.isInLava() && !player.isClimbing() && player.velocity().y() < -0.05D);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent e = context(EntityShootBowEvent.class);
    if (e == null || e.projectile() == null || e.force() <= 0F) {
      return Outcome.MISSED;
    }
    if (UseTimePort.current().factor(use.player(), e.bow().type()) <= 1D) {
      double scale = Math.min(1D + byLevel(getConfig().fasterByLevel, use.level()), 1D / e.force());
      if (scale <= 1D) {
        return Outcome.MISSED;
      }
      EntityRef arrow = e.projectile();
      arrow.setVelocity(arrow.velocity().multiply(scale));
    }
    cue(use.player().location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.TRAIL, FxKind.AESTHETIC, use.player(),
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.END_ROD, 3, 0.1D, 0.1D, 0.1D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Draw your bow faster as you fall or drift with Pocket Watch. A quick shot can reach full strength, with the same speed limit as a full draw.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much faster the bow draws at levels 1, 2 and 3.", impact = "Higher values give fuller shots from short draws.")
    double[] fasterByLevel = {0.35D, 0.6D, 0.9D};
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
  }
}
