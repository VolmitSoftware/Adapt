package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Rift leading Hunter, second ability: a pearl thrown while one of your blood trails shows lands you at its newest
 * point, where the wounded prey stands now.
 */
public final class TrailPearl extends PairAbility<TrailPearl.Config> {
  private static final Rgb BLOOD = new Rgb(170, 20, 20);

  public TrailPearl(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (!RiftMoves.isPearl(e) || getActiveLevel(player) <= 0) {
      return;
    }
    StalkersTrail trail = PairAbility.owned(StalkersTrail.ID, StalkersTrail.class);
    EntityRef prey = trail == null ? null : trail.trailedPrey(player);
    if (!(prey instanceof LivingRef living) || !prey.location().sameWorld(e.from())) {
      return;
    }
    double range = byLevel(getConfig().rangeByLevel, getActiveLevel(player));
    if (prey.location().distanceSquared(e.from()) <= range * range) {
      fire(player, living, prey.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    LivingRef prey = use.target();
    if (e == null || prey == null) {
      return Outcome.MISSED;
    }
    Loc spot = RiftSaveReactions.nearestStandable(prey.location(), 1, 1);
    if (spot == null) {
      return Outcome.MISSED;
    }
    e.setTo(spot.withRotation(e.to().yaw(), e.to().pitch()));
    fx(spot, FxPriority.TRANSITION, FxKind.AESTHETIC, use.player())
        .only(use.player())
        .dustRing(BLOOD, 0.8D, 12, 1.0F);
    fx(e.from(), FxPriority.TRAIL, FxKind.AESTHETIC, use.player())
        .particle(Particles.REVERSE_PORTAL, 8, 0, 0.8D, 0, 0.3D, 0.03D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A pearl thrown while one of your blood trails shows lands you at its newest point.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest the trail's newest point can be from where you threw, in blocks, at levels 1, 2 and 3.", impact = "Higher values let pearls reach prey farther away.")
    double[] rangeByLevel = {24D, 32D, 48D};

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
