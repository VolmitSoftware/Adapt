package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.hunter.HunterKit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Nether leading Hunter, first ability: swap hands while a creature is on your blood trail and a wither skull follows
 * that trail to it, around corners, and counts as a precise kill for Stalker's trophies. No skull is spent.
 */
public final class HuntingSkull extends PairAbility<HuntingSkull.Config> {
  private static final Id HOWL = Id.minecraft("entity.wolf.howl");
  private static final int STEP_TICKS = 2;
  private static final int WAKE_EVERY = 2;
  private static final double AIM_HEIGHT = 0.5D;

  public HuntingSkull(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("skeleton_skull"));
    requires(StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
    statLore(v, Format.f(getConfig().directDamage, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Swap-hands with a creature on your blood trail in range sends the skull; any other swap is left alone. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.isCancelled() || level <= 0) {
      return;
    }
    LivingRef prey = quarry(player, level);
    if (prey != null && readyToFire(player) && fire(player, prey, prey.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  private @Nullable LivingRef quarry(PlayerRef player, int level) {
    StalkersTrail stalkers = HunterKit.stalkers(player);
    EntityRef trailed = stalkers == null ? null : stalkers.trailedPrey(player);
    if (!(trailed instanceof LivingRef prey) || prey instanceof PlayerRef || !prey.isValid() || prey.isDead()
        || !NetherKit.within(player, prey, byLevel(getConfig().rangeByLevel, level))) {
      return null;
    }
    return prey;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef prey = use.target();
    StalkersTrail stalkers = HunterKit.stalkers(player);
    if (prey == null || stalkers == null || !canDamageTarget(player, prey) || isProtectedFriendly(player, prey)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    Flight flight = new Flight(player, prey, route(stalkers.trailPoints(player), player.eyeLocation()));
    Vec3 aim = flight.aim(player.eyeLocation().position(), c);
    EntityRef skull = NetherKit.conjureSkull(this, player, player.eyeLocation().add(aim.multiply(c.muzzle)), aim,
        new NetherKit.SkullShot(c.directDamage, c.blastRadius, c.witherAmplifier, c.witherTicks,
            (LivingRef victim) -> inBlast(victim, prey.uuid())), null);
    if (skull == null) {
      return Outcome.MISSED;
    }
    skull.setVelocity(aim.multiply(c.speed));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    launchCue(player, aim);
    AdaptApi.scheduler().runEntity(skull, () -> step(skull, flight, c.flightTicks), STEP_TICKS);
    return Outcome.QUIET;
  }

  /** The blast hurts the creature the skull hunts and the hostile creatures beside it, never anything claimed. */
  static boolean inBlast(LivingRef victim, UUID prey) {
    return victim.uuid().equals(prey) || (victim.has(EntityTrait.ENEMY) && !TargetRules.claimed(victim));
  }

  /** The trail's points that are in the player's world, oldest first, starting at the one nearest the launch. */
  private static List<Vec3> route(List<Loc> points, Loc from) {
    List<Vec3> path = new ArrayList<>();
    for (Loc point : points) {
      if (point.sameWorld(from)) {
        path.add(point.position());
      }
    }
    int nearest = 0;
    for (int i = 1; i < path.size(); i++) {
      if (path.get(i).distanceSquared(from.position()) < path.get(nearest).distanceSquared(from.position())) {
        nearest = i;
      }
    }
    return path.isEmpty() ? path : new ArrayList<>(path.subList(nearest, path.size()));
  }

  private void step(EntityRef skull, Flight flight, int ticksLeft) {
    Config c = getConfig();
    LivingRef prey = flight.prey;
    if (ticksLeft <= 0 || !skull.isValid() || skull.isDead() || !prey.isValid() || prey.isDead()
        || !skull.location().sameWorld(prey.location())) {
      return;
    }
    Vec3 at = skull.location().position();
    if (at.distanceSquared(prey.location().position()) <= c.creditRange * c.creditRange) {
      StalkersTrail stalkers = HunterKit.stalkers(flight.owner);
      if (stalkers != null) {
        stalkers.creditPreciseKill(flight.owner, prey);
      }
    }
    Vec3 velocity = skull.velocity();
    double speed = Math.max(velocity.length(), c.speed);
    Vec3 heading = velocity.lengthSquared() <= 1.0E-6D ? flight.aim(at, c) : velocity.normalize();
    skull.setVelocity(SkullSteer.bend(heading.multiply(speed), at, flight.waypoint(at, c), c.turnRate));
    if ((ticksLeft / STEP_TICKS) % WAKE_EVERY == 0) {
      trailCue(skull.location(), heading, flight.owner);
    }
    AdaptApi.scheduler().runEntity(skull, () -> step(skull, flight, ticksLeft - STEP_TICKS), STEP_TICKS);
  }

  private void launchCue(PlayerRef player, Vec3 aim) {
    cue(FxAnchors.hand(player, Hand.MAIN_HAND),
        new FxCue(NetherDeclarations.Cues.HUNTING_SKULL, FxArgs.builder().flag("launch", true).vector("to", aim).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .burst(Particles.SMOKE, 6, 0.2D)
            .chord(Sounds.ENTITY_WITHER_SHOOT, 0.5F, 1.2F, HOWL, 0.25F, 0.9F));
  }

  private void trailCue(Loc at, Vec3 heading, PlayerRef owner) {
    cue(at, new FxCue(NetherDeclarations.Cues.HUNTING_SKULL, FxArgs.builder().vector("to", heading).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
            .dustBurst(SkillMaterial.HUNTER_BLOOD, 2, 0.08D, 0.8F)
            .particle(Particles.SMOKE, 1, 0D, 0D, 0D, 0.05D, 0.01D));
  }

  /** One skull's way to its prey: the trail's points in order, then the prey itself. */
  private static final class Flight {
    private final PlayerRef owner;
    private final LivingRef prey;
    private final List<Vec3> points;
    private int next;

    private Flight(PlayerRef owner, LivingRef prey, List<Vec3> points) {
      this.owner = owner;
      this.prey = prey;
      this.points = points;
    }

    /** The direction from {@code from} to where the skull should head now. */
    private Vec3 aim(Vec3 from, Config c) {
      Vec3 to = waypoint(from, c).subtract(from);
      return to.lengthSquared() <= 1.0E-6D ? new Vec3(0D, 0D, 1D) : to.normalize();
    }

    /** The next trail point not yet reached, or the prey once the trail is done or the prey is close. */
    private Vec3 waypoint(Vec3 from, Config c) {
      Vec3 body = prey.location().position().add(0D, prey.height() * AIM_HEIGHT, 0D);
      if (from.distanceSquared(body) <= c.finishRange * c.finishRange) {
        return body;
      }
      while (next < points.size() && from.distanceSquared(points.get(next)) <= c.reach * c.reach) {
        next++;
      }
      return next < points.size() ? points.get(next).add(0D, prey.height() * AIM_HEIGHT, 0D) : body;
    }
  }

  @ConfigDescription("Swap hands while trailing a wounded creature to send a wither skull after it along its blood trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the trailed creature may be, in blocks, at levels 1, 2 and 3.", impact = "Higher values finish prey from further away.")
    double[] rangeByLevel = {32D, 48D, 64D};
    @ConfigDoc(value = "Damage the skull deals to the creature it strikes.", impact = "Higher values hit harder.")
    double directDamage = 8D;
    @ConfigDoc(value = "Radius of the skull blast in blocks.", impact = "Higher values catch more creatures beside the prey.")
    double blastRadius = 2D;
    @ConfigDoc(value = "Wither level a struck creature gets, 0 for I.", impact = "Higher values wither faster.")
    int witherAmplifier = 1;
    @ConfigDoc(value = "Ticks the Wither lasts.", impact = "Higher values wither for longer.")
    int witherTicks = 100;
    @ConfigDoc(value = "Blocks the skull moves each tick.", impact = "Higher values reach prey sooner.")
    double speed = 1.1D;
    @ConfigDoc(value = "How sharply the skull turns each step toward its next trail point, from 0 to 1.", impact = "Higher values corner harder.")
    double turnRate = 0.35D;
    @ConfigDoc(value = "Ticks the skull keeps flying before it gives up.", impact = "Higher values follow long trails.")
    int flightTicks = 160;
    @ConfigDoc(value = "Blocks from a trail point at which the skull moves on to the next.", impact = "Higher values cut corners.")
    double reach = 2.5D;
    @ConfigDoc(value = "Blocks from the prey at which the skull leaves the trail and homes on it.", impact = "Higher values head straight for the prey sooner.")
    double finishRange = 6D;
    @ConfigDoc(value = "Blocks from the prey inside which a kill counts as precise for Stalker's trophies.", impact = "Higher values credit the kill earlier in flight.")
    double creditRange = 10D;
    @ConfigDoc(value = "How far in front of your eyes the skull appears, in blocks.", impact = "Higher values clear your body.")
    double muzzle = 1.2D;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
