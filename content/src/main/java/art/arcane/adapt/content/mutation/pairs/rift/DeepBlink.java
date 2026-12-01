package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWater;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.function.Predicate;

/**
 * Rift leading Seaborne, first ability: a Rift Blink underwater reaches further and refills air, and a pearl thrown
 * underwater flies straight. Phase Step, the mutated line's blink, only takes a double jump with the feet in water from
 * players who hold this.
 */
public final class DeepBlink extends PairAbility<DeepBlink.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final int TICKS_PER_BUBBLE = 30;
  private final Predicate<PlayerRef> underwaterBlink = (PlayerRef player) -> getActiveLevel(player) > 0;

  public DeepBlink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    PhaseStep.underwaterWhile(underwaterBlink);
  }

  @Override
  public void unregister() {
    PhaseStep.stopUnderwater(underwaterBlink);
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceMultiplierByLevel, level), 2), 1);
    statLore(v, byLevel(getConfig().bubblesByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (!RiftBlinkShifts.blinked(e) || !player.isInWater() || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.to(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    if (!ENDER_PEARL.equals(pearl.type()) || !(pearl.shooter() instanceof PlayerRef player) || !player.isInWater()
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, pearl.location(), false, pearl);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent blink = context(PlayerTeleportEvent.class);
    if (blink != null) {
      return deepen(use, blink);
    }
    ProjectileRef pearl = context(ProjectileRef.class);
    if (pearl == null || pearl.isDead()) {
      return Outcome.MISSED;
    }
    Vec3 launch = pearl.velocity();
    pearl.setGravity(false);
    keepStraight(pearl, launch, Math.max(1, getConfig().straightPearlTicks));
    return Outcome.INSTANT;
  }

  private Outcome deepen(BlockUse use, PlayerTeleportEvent e) {
    PlayerRef player = use.player();
    double travelled = e.from().sameWorld(e.to()) ? e.from().distance(e.to()) : 0D;
    double multiplier = Math.max(1D, byLevel(getConfig().distanceMultiplierByLevel, use.level()));
    Loc further = RiftBlinkShifts.stretched(e, travelled * (multiplier - 1D));
    if (further != null) {
      RiftBlinkShifts.redirect(e, further);
    }
    int air = player.remainingAir() + (byLevel(getConfig().bubblesByLevel, use.level()) * TICKS_PER_BUBBLE);
    player.setRemainingAir(Math.min(player.maximumAir(), air));
    fx(e.to().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .burst(Particles.BUBBLE, 12, 0.5D);
    return Outcome.INSTANT;
  }

  private void keepStraight(ProjectileRef pearl, Vec3 launch, int ticksLeft) {
    AdaptApi.scheduler().runEntity(pearl, () -> {
      if (!pearl.isValid() || pearl.isDead()) {
        return;
      }
      if (!inWater(pearl) || ticksLeft <= 1) {
        pearl.setGravity(true);
        return;
      }
      pearl.setVelocity(launch);
      keepStraight(pearl, launch, ticksLeft - 1);
    }, 1L);
  }

  /** The pearl's own water flag stays false until its first tick, so the block it is in counts too. */
  private static boolean inWater(ProjectileRef pearl) {
    return pearl.isInWater() || SeaborneWater.isWater(pearl.world().blockAt(pearl.location()));
  }

  @ConfigDescription("Rift Blink underwater goes further and refills air; pearls thrown underwater fly straight.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blink length multiplier underwater at levels 1, 2 and 3.", impact = "Higher values carry underwater blinks further.")
    double[] distanceMultiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Air bubbles refilled by an underwater blink at levels 1, 2 and 3; one bubble is 30 ticks of air.", impact = "Higher values let you stay under longer.")
    int[] bubblesByLevel = {3, 5, 10};
    @ConfigDoc(value = "Longest time an underwater pearl keeps flying straight, in ticks.", impact = "Higher values keep long pearl throws level; the pearl falls again once it leaves the water.")
    int straightPearlTicks = 60;
  }
}
