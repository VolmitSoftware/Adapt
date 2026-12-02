package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Rift leading Hunter, second ability: a pearl thrown while one of your blood trails shows lands you at its newest
 * point, where the wounded prey stands now.
 */
public final class TrailPearl extends PairAbility<TrailPearl.Config> {
  private static final Id CUE = Id.adapt("rift/trail_pearl");

  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final Id BLOOD_GLASS = Id.minecraft("red_stained_glass");

  public TrailPearl(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  /** A pearl thrown while a trail shows carries a tether to the trailed prey, so the drop point is plain to see. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    if (!ENDER_PEARL.equals(pearl.type()) || !(pearl.shooter() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0) {
      return;
    }
    StalkersTrail trail = PairAbility.owned(StalkersTrail.ID, StalkersTrail.class);
    EntityRef prey = trail == null ? null : trail.trailedPrey(player);
    double range = byLevel(getConfig().rangeByLevel, getActiveLevel(player));
    if (prey != null && prey.location().sameWorld(player.location())
        && prey.location().distanceSquared(player.location()) <= range * range) {
      FxArgs.Builder args = RiftCues.path(FxArgs.builder().entity("target", prey.uuid()), pearl.location(),
          prey.location().add(0D, prey.height() * 0.5D, 0D));
      Fx.attach(this, pearl, new FxCue(CUE, args.build()), FxKind.AESTHETIC, player);
    }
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
    if (!(prey instanceof LivingRef living) || !prey.location().sameWorld(RiftMoves.from(e))) {
      return;
    }
    double range = byLevel(getConfig().rangeByLevel, getActiveLevel(player));
    if (prey.location().distanceSquared(RiftMoves.from(e)) <= range * range) {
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
    Loc standable = RiftSaveReactions.nearestStandable(prey.location(), 1, 1);
    PlayerRef player = use.player();
    double eye = player.eyeLocation().y() - player.location().y();
    Loc from = RiftMoves.from(e);
    Loc spot = standable == null || !RiftBlinkPath.hasClearSight(from.add(0D, eye, 0D), standable.add(0D, eye, 0D)) ? null
        : RiftBlinkShifts.admit(this, e, standable.withRotation(e.to().yaw(), e.to().pitch()));
    if (spot == null) {
      return Outcome.MISSED;
    }
    e.setTo(spot);
    RiftFidelity.tear(this, spot, use.player());
    cue(spot, FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter cueFx) -> {
      if (DisplayRig.fallbackViewer(use.player())) {
        GolemRigs.wave(this, spot, 0.05D, BLOOD_GLASS, 14, 1.4D, 0.5D, 8, FxKind.AESTHETIC, use.player(),
            (PlayerRef viewer) -> viewer.uuid().equals(use.player().uuid()));
      }
    });
    cue(RiftMoves.from(e), FxCue.of(CUE), FxPriority.TRAIL, FxKind.AESTHETIC, use.player(), (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 8, 0, 0.8D, 0, 0.3D, 0.03D));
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
