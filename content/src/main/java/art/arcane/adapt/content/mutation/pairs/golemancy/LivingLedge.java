package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.agility.AgilityWallLatch;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Golemancy leading Agility, first ability: a held Super Jump beside one of your iron or copper golems has it throw
 * you far along your look, giving back a spent dash and your wall latches, with the next landing waived up to the
 * arc's height. Your golems also count as walls for Wall Jump, and a release off one launches harder.
 */
public final class LivingLedge extends PairAbility<LivingLedge.Config> {
  /** Player flight in the air, per tick: gravity, the vertical drag and the horizontal drag. */
  private static final double GRAVITY = 0.08D;
  private static final double VERTICAL_DRAG = 0.98D;
  private static final double AIR_DRAG = 0.91D;
  private static final int FLIGHT_TICKS = 400;
  private static final int SEARCH_STEPS = 30;
  /** Past an iron golem's half width, so a golem whose side is in reach is found by its centre. */
  private static final double BODY_PAD = 1.5D;
  private static final AtomicReference<LivingLedge> LIVE = new AtomicReference<>();

  static {
    AgilityWallLatch.registerSurface(new GolemFace());
  }

  private final Golems.Cooldowns golems = new Golems.Cooldowns();
  private final Map<UUID, Waiver> waivers = new ConcurrentHashMap<>();
  private final Set<UUID> touched = ConcurrentHashMap.newKeySet();

  public LivingLedge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("scaffolding"));
    LIVE.set(this);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().heightByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().latchReleaseBonusByLevel, level), 0), 3);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 4);
  }

  @Override
  public void unregister() {
    LIVE.compareAndSet(this, null);
    golems.clear();
    waivers.clear();
    touched.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || skyrunner(player) == null || !AgilitySuperJump.charging(player) || unsteady(player)) {
      return;
    }
    long now = System.currentTimeMillis();
    GolemHandle golem = OwnedGolems.nearest(player, player.location(), getConfig().throwReach,
        (GolemHandle h) -> sturdy(h) && h.entity().isOnGround() && golems.ready(h.id(), now));
    if (golem != null) {
      fire(player, golem.entity(), golem.entity().location(), false, golem);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    PlayerRef player = use.player();
    if (golem == null) {
      return Outcome.MISSED;
    }
    golems.start(golem.id(), System.currentTimeMillis(), byLevel(getConfig().golemCooldownMillisByLevel, use.level()));
    MobRef body = golem.entity();
    AccentPort.current().play(body, AccentPort.Accent.CROUCH);
    double jumpedFrom = player.location().y();
    int level = use.level();
    AdaptApi.scheduler().runEntity(player, () -> hurl(player, body, level, jumpedFrom), getConfig().braceTicks);
    return Outcome.QUIET;
  }

  /** The golem straightens and throws: the launch, the held carry, the brace and the landing waiver. */
  private void hurl(PlayerRef player, MobRef body, int level, double jumpedFrom) {
    if (!player.isValid() || player.isDead() || !body.isValid() || !player.location().sameWorld(body.location())) {
      return;
    }
    Arc arc = arc(player.location().direction(), level, getConfig());
    MotionPush.velocity(player, arc.launch());
    player.setFallDistance(0F);
    for (int tick = 1; tick <= arc.carryTicks(); tick++) {
      AdaptApi.scheduler().runEntity(player, () -> MotionPush.add(player, arc.carry()), tick);
    }
    long now = System.currentTimeMillis();
    double lifted = Math.max(0D, player.location().y() - jumpedFrom);
    waivers.put(player.uuid(), new Waiver(arc.apex() + lifted + getConfig().fallMarginBlocks, now,
        now + getConfig().waiverMillis));
    AccentPort.current().play(body, AccentPort.Accent.ARMS_RAISED);
    boolean staggered = brace(player, body);
    AdaptApi.scheduler().runEntity(player, () -> refill(player), 1L);
    Vec3 hands = body.location().position().add(0D, body.height() * 0.55D, 0D);
    cue(player.location(), new FxCue(GolemancyDeclarations.CUE_LIVING_LEDGE, FxArgs.builder()
            .vector("launch", arc.launch()).vector("hands", hands).flag("staggered", staggered).flag("latch", false).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          fx.burst(Particles.CLOUD, 6, 0.25D).sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.9F, 1.0F);
          if (staggered) {
            fx.sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.6F, 0.6F);
          }
        });
  }

  /** Knocks the mobs beside the golem away from it; players, pets and golems are never moved. */
  private boolean brace(PlayerRef player, MobRef body) {
    Vec3 center = body.location().position();
    double radius = getConfig().braceRadius;
    double speed = getConfig().braceKnockback * getConfig().knockbackSpeedPerBlock;
    boolean any = false;
    for (EntityRef entity : body.world().nearbyEntities(center, radius, radius, radius)) {
      if (!(entity instanceof LivingRef mob) || mob instanceof PlayerRef || mob.isDead() || TargetRules.claimed(mob)
          || mob.location().position().distanceSquared(center) > radius * radius || !canPVE(player, mob)
          || !TargetRules.movable(player, mob)) {
        continue;
      }
      Vec3 away = mob.location().position().subtract(center).withY(0D);
      Vec3 push = away.lengthSquared() < 1.0E-6D ? player.location().direction().withY(0D) : away;
      if (push.lengthSquared() < 1.0E-6D) {
        continue;
      }
      Vec3 velocity = push.normalize().multiply(speed).withY(getConfig().braceLift);
      AdaptApi.scheduler().runEntity(mob, () -> mob.setVelocity(velocity));
      any = true;
    }
    return any;
  }

  /** One spent dash charge back, and every wall latch, as the throw leaves the ground. */
  private static void refill(PlayerRef player) {
    Skyrunner sky = skyrunner(player);
    if (sky != null) {
      sky.refundCharge(player);
      sky.wallRefreshes.remove(player.uuid());
    }
  }

  /**
   * Skyrunner when the player works it: on a mutated Agility line it holds Super Jump, Wall Jump and Air Dash, whose
   * originals read level 0.
   */
  private static @Nullable Skyrunner skyrunner(PlayerRef player) {
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    return sky != null && sky.getActiveLevel(player) > 0 ? sky : null;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    if (player.isOnGround()) {
      touched.remove(id);
      Waiver waiver = waivers.get(id);
      if (waiver != null && System.currentTimeMillis() - waiver.armedAt() >= getConfig().settleMillis) {
        AdaptApi.scheduler().runEntity(player, () -> waivers.remove(id, waiver), 2L);
      }
      return;
    }
    Skyrunner sky = touched.contains(id) || getActiveLevel(player) <= 0 ? null : skyrunner(player);
    if (sky == null || GolemFace.touching(player, getConfig().latchReach) == null) {
      return;
    }
    touched.add(id);
    sky.wallRefreshes.remove(id);
    cue(player.location(), new FxCue(GolemancyDeclarations.CUE_LIVING_LEDGE, FxArgs.builder()
            .vector("launch", Vec3.ZERO).vector("hands", player.location().position()).flag("staggered", false)
            .flag("latch", true).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.sound(Sounds.ENTITY_IRON_GOLEM_STEP, 0.4F, 1.3F));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Waiver waiver = waivers.remove(player.uuid());
    if (waiver != null && System.currentTimeMillis() <= waiver.until() && player.fallDistance() <= waiver.maxFall()) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    waivers.remove(e.player().uuid());
    touched.remove(e.player().uuid());
  }

  private static boolean sturdy(GolemHandle handle) {
    return handle.body() == GolemBody.IRON || handle.body() == GolemBody.COPPER;
  }

  private static boolean unsteady(PlayerRef player) {
    return player.isGliding() || player.isFlying() || player.vehicle() != null || player.isSwimming() || player.isInWater();
  }

  /**
   * The throw for a look: straight up to the level's height when the look is steeply up, else along the look's heading
   * at the throw angle, as fast as the level's reach needs. Where the speed cap stops short of the reach, the carry
   * holds the horizontal speed against air drag for as many ticks as it takes, so the speed never passes the cap.
   */
  static Arc arc(Vec3 look, int level, Config config) {
    double cap = config.windChargePush * config.launchCapShare;
    Vec3 flat = look.withY(0D);
    if (look.y() >= Math.sin(Math.toRadians(config.upPitchDegrees)) || flat.lengthSquared() < 1.0E-6D) {
      double vy = upSpeed(byLevel(config.heightByLevel, level), cap);
      return new Arc(new Vec3(0D, vy, 0D), Vec3.ZERO, 0, apex(vy), 0D);
    }
    Vec3 heading = flat.normalize();
    double angle = Math.toRadians(config.throwAngleDegrees);
    double reach = byLevel(config.reachByLevel, level);
    double speed = cap;
    int carry = 0;
    if (range(cap * Math.cos(angle), cap * Math.sin(angle), 0) >= reach) {
      double low = 0D;
      double high = cap;
      for (int step = 0; step < SEARCH_STEPS; step++) {
        double mid = (low + high) / 2D;
        if (range(mid * Math.cos(angle), mid * Math.sin(angle), 0) >= reach) {
          high = mid;
        } else {
          low = mid;
        }
      }
      speed = high;
    } else {
      while (carry < config.maxCarryTicks && range(cap * Math.cos(angle), cap * Math.sin(angle), carry) < reach) {
        carry++;
      }
    }
    double horizontal = speed * Math.cos(angle);
    double vertical = speed * Math.sin(angle);
    return new Arc(heading.multiply(horizontal).withY(vertical), heading.multiply(horizontal * (1D - AIR_DRAG)), carry,
        apex(vertical), range(horizontal, vertical, carry));
  }

  /** Blocks flown before falling back to the launch height, holding the horizontal speed for {@code carry} ticks. */
  static double range(double horizontal, double vertical, int carry) {
    double x = 0D;
    double y = 0D;
    double vh = horizontal;
    double vy = vertical;
    for (int tick = 0; tick < FLIGHT_TICKS; tick++) {
      x += vh;
      y += vy;
      vy = (vy - GRAVITY) * VERTICAL_DRAG;
      if (tick >= carry) {
        vh *= AIR_DRAG;
      }
      if (y <= 0D && tick > 0) {
        break;
      }
    }
    return x;
  }

  static double apex(double vertical) {
    double y = 0D;
    double vy = vertical;
    while (vy > 0D) {
      y += vy;
      vy = (vy - GRAVITY) * VERTICAL_DRAG;
    }
    return y;
  }

  private static double upSpeed(double height, double cap) {
    if (apex(cap) <= height) {
      return cap;
    }
    double low = 0D;
    double high = cap;
    for (int step = 0; step < SEARCH_STEPS; step++) {
      double mid = (low + high) / 2D;
      if (apex(mid) >= height) {
        high = mid;
      } else {
        low = mid;
      }
    }
    return high;
  }

  /** A throw: launch velocity, the push added each carry tick, how many ticks, the apex and the flat reach. */
  record Arc(Vec3 launch, Vec3 carry, int carryTicks, double apex, double reach) {
  }

  /** The next landing's fall waiver: falls up to {@code maxFall} blocks are free until {@code until}. */
  private record Waiver(double maxFall, long armedAt, long until) {
  }

  /** The holder's own awake iron and copper golems as latch faces for Wall Jump and Skyrunner. */
  private static final class GolemFace implements AgilityWallLatch.LatchSurface {
    @Override
    public @Nullable Box face(PlayerRef player, double reach) {
      LivingLedge live = LIVE.get();
      return live == null || live.getActiveLevel(player) <= 0 ? null : touching(player, reach);
    }

    @Override
    public double releaseScale(PlayerRef player) {
      LivingLedge live = LIVE.get();
      int level = live == null ? 0 : live.getActiveLevel(player);
      return level <= 0 ? 1D : 1D + byLevel(live.getConfig().latchReleaseBonusByLevel, level);
    }

    /** The box of the player's nearest own iron or copper golem within {@code reach} of their side, or null. */
    static @Nullable Box touching(PlayerRef player, double reach) {
      Loc at = player.location();
      for (GolemHandle golem : OwnedGolems.within(player, at, reach + BODY_PAD, LivingLedge::sturdy)) {
        Box box = golem.entity().boundingBox();
        double dx = Math.max(Math.max(box.minX() - at.x(), 0D), at.x() - box.maxX());
        double dz = Math.max(Math.max(box.minZ() - at.z(), 0D), at.z() - box.maxZ());
        if (dx * dx + dz * dz <= reach * reach && at.y() <= box.maxY() && at.y() + player.height() >= box.minY()) {
          return box;
        }
      }
      return null;
    }
  }

  @ConfigDescription("Hold Super Jump beside your iron or copper golem and jump to be thrown; your golems count as walls for Wall Jump.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of flat reach of a throw at levels 1, 2 and 3.", impact = "Higher values throw you farther.")
    double[] reachByLevel = {12D, 17D, 22D};
    @ConfigDoc(value = "Blocks of height of a throw straight up at levels 1, 2 and 3.", impact = "Higher values throw you higher.")
    double[] heightByLevel = {8D, 11D, 14D};
    @ConfigDoc(value = "Time each golem waits between two throws at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let one golem throw you more often.")
    long[] golemCooldownMillisByLevel = {6_000L, 5_000L, 4_000L};
    @ConfigDoc(value = "Extra launch of a Wall Jump release off a golem at levels 1, 2 and 3. 0.25 is 25% harder.", impact = "Higher values launch harder off golems.")
    double[] latchReleaseBonusByLevel = {0.25D, 0.4D, 0.6D};
    @ConfigDoc(value = "Blocks from a golem within which a held Super Jump is thrown.", impact = "Higher values throw from farther away.")
    double throwReach = 2D;
    @ConfigDoc(value = "Blocks from a golem's side within which you latch onto it.", impact = "Higher values latch from farther away.")
    double latchReach = 1.2D;
    @ConfigDoc(value = "Ticks the golem crouches before it throws.", impact = "Higher values give a chaser longer to react.")
    int braceTicks = 4;
    @ConfigDoc(value = "Blocks around the golem within which mobs are knocked back by its brace.", impact = "Higher values clear a wider space.")
    double braceRadius = 2.5D;
    @ConfigDoc(value = "Blocks a braced mob is knocked away.", impact = "Higher values push mobs farther.")
    double braceKnockback = 3D;
    @ConfigDoc(value = "Sideways speed per block of knockback, in blocks per tick.", impact = "Higher values push mobs farther per block.")
    double knockbackSpeedPerBlock = 0.16D;
    @ConfigDoc(value = "Upward speed of a braced mob.", impact = "Higher values lift mobs as they stagger.")
    double braceLift = 0.35D;
    @ConfigDoc(value = "Speed a wind charge's burst gives a player, in blocks per tick.", impact = "Sets the base of the launch cap.")
    double windChargePush = 1.22D;
    @ConfigDoc(value = "Most launch speed as a share of a wind charge's push.", impact = "Higher values allow faster launches; too high and clients rubber-band.")
    double launchCapShare = 1.6D;
    @ConfigDoc(value = "Degrees above level a forward throw leaves at.", impact = "Higher values throw on a taller arc.")
    double throwAngleDegrees = 25D;
    @ConfigDoc(value = "Degrees above level you must look to be thrown straight up.", impact = "Lower values throw you up from flatter looks.")
    double upPitchDegrees = 60D;
    @ConfigDoc(value = "Most ticks a throw holds its forward speed against air drag to reach its full distance.", impact = "Higher values let capped throws reach farther.")
    int maxCarryTicks = 12;
    @ConfigDoc(value = "Blocks of fall above the throw's apex the landing still waives.", impact = "Higher values forgive higher landings.")
    double fallMarginBlocks = 4D;
    @ConfigDoc(value = "Longest a throw's landing waiver lasts, in milliseconds.", impact = "Higher values keep the waiver for longer flights.")
    long waiverMillis = 10_000L;
    @ConfigDoc(value = "Time after a throw before touching ground ends the waiver, in milliseconds.", impact = "Keeps the push-off frame from ending the waiver.")
    long settleMillis = 250L;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
