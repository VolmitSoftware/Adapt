package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Excavation, second ability: sneak and use a mace on soft ground to sink in, tunnel a short way
 * under the surface the way you look, and erupt as a smash from a set height on everything above. The whole path must
 * be natural soft ground you may dig; the eruption spends its height whether or not it hits and leaves no fall.
 */
public final class MoleStrike extends PairAbility<MoleStrike.Config> {
  static final Id CUE = Id.adapt("kinetics/mole_strike");
  private static final Id SMASH = Id.minecraft("item.mace.smash_ground_heavy");
  private static final int GEYSER_PARTS = 4;
  private static final int GEYSER_TICKS = 12;
  private static final Vec3 PART_SIZE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 PART_PIVOT = new Vec3(0.5D, 0.5D, 0.5D);
  private final Map<UUID, Tunnel> tunnels = new ConcurrentHashMap<>();

  public MoleStrike(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("suspicious_sand"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().eruptionFallByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 1), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    for (Tunnel tunnel : List.copyOf(tunnels.values())) {
      surface(tunnel);
    }
    tunnels.clear();
    super.unregister();
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (!e.action().isRightClick() || e.hand() != Hand.MAIN_HAND || !p.isSneaking()
        || !ItemKinds.isMace(p.inventory().mainHand()) || tunnels.containsKey(p.uuid()) || getActiveLevel(p) <= 0
        || p.vehicle() != null || p.isGliding() || p.isSwimming() || p.isInWater()) {
      return;
    }
    fire(p, null, p.location(), false, e);
  }

  /** No suffocation or fall damage while under the ground. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p && tunnels.containsKey(p.uuid())
        && (e.cause() == DamageCause.SUFFOCATION || e.cause() == DamageCause.FALL)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Tunnel tunnel = tunnels.get(e.player().uuid());
    if (tunnel != null) {
      surface(tunnel);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    Tunnel tunnel = tunnels.remove(e.player().uuid());
    if (tunnel != null && tunnel.hidden()) {
      e.player().setInvisible(tunnel.wasInvisible());
      e.player().setCollidable(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    BlockRef start = KineticsKit.ground(p);
    if (!diggable(p, start)) {
      return Outcome.MISSED;
    }
    Vec3 facing = Vec3.fromRotation(p.location().yaw(), 0F).withY(0D).normalize();
    List<BlockRef> path = path(p, start, facing, byLevel(c.distanceByLevel, use.level()));
    if (path.isEmpty()) {
      return Outcome.MISSED;
    }
    BlockRef end = path.get(path.size() - 1);
    Loc origin = p.location();
    Loc arrival = end.location().add(0.5D, 1D, 0.5D).withRotation(origin.yaw(), origin.pitch());
    Loc admitted = RiftBlink.admitPredicted(this, p, origin, arrival);
    if (admitted == null) {
      return Outcome.MISSED;
    }
    double fall = byLevel(c.eruptionFallByLevel, use.level());
    Vec3 velocity = admitted.position().subtract(origin.position()).multiply(1D / c.travelTicks);
    boolean phased = MotionPush.phase(p, velocity, c.travelTicks);
    Tunnel tunnel = new Tunnel(p, path, admitted, fall, !phased, p.isInvisible());
    tunnels.put(p.uuid(), tunnel);
    p.setFallDistance(0F);
    trail(p, start, facing, path.size());
    if (phased) {
      AdaptApi.scheduler().runEntity(p, () -> erupt(tunnel, p.location()), c.travelTicks);
    } else {
      p.setInvisible(true);
      p.setCollidable(false);
      step(tunnel, 1);
    }
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** Natural soft ground the player may dig. */
  private boolean diggable(PlayerRef p, BlockRef block) {
    return KineticsKit.soft(block.type()) && !XpProvenance.wasPlaced(block) && canBlockBreak(p, block.location());
  }

  /** The soft surface blocks under the way ahead, at most {@code distance}; it stops before the first that is not. */
  private List<BlockRef> path(PlayerRef p, BlockRef start, Vec3 facing, int distance) {
    List<BlockRef> path = new ArrayList<>();
    Vec3 from = p.location().position();
    int y = start.pos().y();
    for (int step = 1; step <= distance; step++) {
      Vec3 at = from.add(facing.multiply(step));
      BlockRef top = FaultLine.surface(start, (int) Math.floor(at.x()), y, (int) Math.floor(at.z()));
      if (top == null || !diggable(p, top)) {
        break;
      }
      path.add(top);
      y = top.pos().y();
    }
    return path;
  }

  /**
   * One stepped teleport of the fallback move, a block under the surface, every {@code fallbackStepTicks}; at the end
   * the player comes up at the arrival and erupts. A step the teleport checks refuse ends the tunnel where it is.
   */
  private void step(Tunnel tunnel, int index) {
    PlayerRef p = tunnel.player();
    if (tunnels.get(p.uuid()) != tunnel || !p.isOnline() || p.isDead()) {
      return;
    }
    Config c = getConfig();
    int steps = Math.max(1, (int) Math.ceil((double) c.travelTicks / c.fallbackStepTicks));
    if (index > steps) {
      erupt(tunnel, tunnel.arrival());
      return;
    }
    List<BlockRef> path = tunnel.path();
    BlockRef under = path.get(Math.min(path.size() - 1, (int) Math.floor((path.size() - 1D) * index / steps)));
    Loc here = p.location();
    Loc next = under.location().add(0.5D, 0D, 0.5D).withRotation(here.yaw(), here.pitch());
    if (RiftBlink.admitPredicted(this, p, here, next) == null) {
      erupt(tunnel, here.add(0D, 1D, 0D));
      return;
    }
    p.teleport(next, TeleportCause.PLUGIN);
    p.setFallDistance(0F);
    AdaptApi.scheduler().runEntity(p, () -> step(tunnel, index + 1), c.fallbackStepTicks);
  }

  /** The eruption: a smash from the stored height on everything near, spent at once, and no fall after it. */
  private void erupt(Tunnel tunnel, Loc at) {
    PlayerRef p = tunnel.player();
    if (tunnels.get(p.uuid()) != tunnel) {
      return;
    }
    Loc top = at.withRotation(p.location().yaw(), p.location().pitch());
    if (tunnel.hidden()) {
      p.teleport(top, TeleportCause.PLUGIN);
    }
    surface(tunnel);
    Config c = getConfig();
    ItemRef weapon = p.inventory().mainHand();
    for (LivingRef foe : KineticsKit.foes(this, p, top, c.radius, KineticsKit.MAX_CREATURES)) {
      if (!TargetRules.harmable(this, p, foe)) {
        continue;
      }
      double damage = MaceSmash.damageFor(weapon, tunnel.fall(), foe);
      boolean movable = foe instanceof PlayerRef || TargetRules.movable(p, foe);
      AdaptApi.scheduler().runEntity(foe, () -> {
        if (!foe.isValid() || foe.isDead()) {
          return;
        }
        AbilityDamage.deal(foe, damage, p);
        if (movable) {
          Vec3 velocity = foe.velocity();
          foe.setVelocity(new Vec3(velocity.x(), ThreshingWind.launchSpeed(c.throwBlocks), velocity.z()));
        }
      });
    }
    geyser(p, top);
  }

  /** Ends the tunnel: the stored height is dropped, the fall cleared and a hidden player shown again. */
  private void surface(Tunnel tunnel) {
    PlayerRef p = tunnel.player();
    tunnels.remove(p.uuid(), tunnel);
    p.setFallDistance(0F);
    if (tunnel.hidden()) {
      p.setInvisible(tunnel.wasInvisible());
      p.setCollidable(true);
    }
  }

  /** A dust line races over the surface from the dive to the eruption. */
  private void trail(PlayerRef p, BlockRef start, Vec3 facing, int length) {
    Loc floor = start.location().add(0.5D, 1D, 0.5D);
    Vec3 span = facing.multiply(length);
    cue(floor, new FxCue(CUE, KineticsKit.args(this).integer("phase", 0).vector("direction", facing)
            .number("length", length).id("block", start.type()).integer("ticks", getConfig().travelTicks).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .line(Particles.blockCrack(start.state()), span.x(), 0D, span.z(), length * 2)
            .sound(Id.minecraft("block.rooted_dirt.break"), 0.7F, 0.8F));
  }

  /** The ground bursts up round the eruption as a geyser of its own blocks, with the mace's heavy smash. */
  private void geyser(PlayerRef p, Loc top) {
    BlockRef ground = KineticsKit.ground(p);
    Id block = ground.isSolid() ? ground.type() : Id.minecraft("dirt");
    cue(top, new FxCue(CUE, KineticsKit.args(this).integer("phase", 1).number("radius", getConfig().radius)
            .id("block", block).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          fx.particle(Particles.blockCrack(ground.state()), 24, 0D, 0.3D, 0D, 0.8D, 0.35D)
              .sound(SMASH, 1F, 0.9F);
          plainGeyser(p, top, block);
        });
  }

  /** Viewers without cues see a few blocks of the ground thrown up round the eruption and falling back. */
  private void plainGeyser(PlayerRef p, Loc top, Id block) {
    DisplayRig rig = DisplayRig.open(this, top, 32D, GEYSER_TICKS + 2, FxKind.AESTHETIC, p, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    for (int i = 0; i < GEYSER_PARTS; i++) {
      double angle = (Math.PI * 2D * i) / GEYSER_PARTS;
      Vec3 out = new Vec3(Math.cos(angle) * 0.8D, 0D, Math.sin(angle) * 0.8D);
      RigTimeline.Pose arc = (int tick) -> {
        double t = Math.min(1D, tick / (double) GEYSER_TICKS);
        Vec3 at = out.multiply(0.5D + t).add(0D, 2.4D * t * (1D - t), 0D);
        return DisplayRig.pinned(at, Quat.axisAngle(1F, 0F, 0F, (float) (t * Math.PI)), PART_SIZE, PART_PIVOT);
      };
      BlockDisplayRef part = rig.block(block, arc.at(0), null);
      if (part != null) {
        RigTimeline.on(rig, 1).length(GEYSER_TICKS).motion(part, arc).start();
      }
    }
  }

  /** One dive: the path under the surface, where it comes up, the height it erupts with, and the fallback state. */
  private record Tunnel(PlayerRef player, List<BlockRef> path, Loc arrival, double fall, boolean hidden,
                        boolean wasInvisible) {
  }

  @ConfigDescription("Sneak and use a mace on soft ground to tunnel a short way and burst up as a smash under whatever stands there.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tunnel length at levels 1, 2 and 3, in blocks.", impact = "Higher values reach foes farther away.")
    int[] distanceByLevel = {6, 8, 10};
    @ConfigDoc(value = "Fall the eruption counts as a smash from at levels 1, 2 and 3, in blocks.", impact = "Higher values make the eruption hit harder.")
    double[] eruptionFallByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Reach of the eruption, in blocks.", impact = "Higher values hit more of a group.")
    double radius = 2.5D;
    @ConfigDoc(value = "How high the eruption throws creatures, in blocks.", impact = "Higher values throw them higher.")
    double throwBlocks = 2D;
    @ConfigDoc(value = "Ticks the tunnel takes.", impact = "Higher values make the move slower and easier to read.")
    int travelTicks = 12;
    @ConfigDoc(value = "Ticks between the stepped teleports for clients without motion kernels.", impact = "Lower values move them more smoothly.")
    int fallbackStepTicks = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
