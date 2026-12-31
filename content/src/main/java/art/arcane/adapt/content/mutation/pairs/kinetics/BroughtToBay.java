package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.kinetics.KineticsPin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.hunter.HunterKit;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Kinetics leading Hunter, first ability: a mace smash or running spear hit on prey leaving your Blood Trail hurls it
 * along your swing. A wall or another creature on its way hurts it for a share of the hit and pins it.
 */
public final class BroughtToBay extends PairAbility<BroughtToBay.Config> {
  static final Id CUE = Id.adapt("kinetics/brought_to_bay");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id SMASH_GROUND = Id.minecraft("item.mace.smash_ground_heavy");
  private static final Id HURT_THUD = Id.minecraft("entity.generic.big_fall");
  private static final double HORIZONTAL_EPSILON = 1.0E-4D;
  private final Map<UUID, KineticsKit.Run> runs = playerState();
  private final Map<UUID, Smashed> smashes = playerState();
  private final Map<UUID, Long> thrownUntil = new ConcurrentHashMap<>();
  private final KineticsPin pin = new KineticsPin(this);

  public BroughtToBay(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
    requires(HunterBloodTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().throwByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().impactShareByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().pinTicksByLevel, level) * 50D, 1), 3);
  }

  @Override
  public void unregister() {
    thrownUntil.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      KineticsKit.track(runs, e);
    }
  }

  /** Paper and the mod loaders post the smash before its hit; remember which creature it was on. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      smashes.put(p.uuid(), new Smashed(e.target().uuid(), AdaptApi.clock().tick()));
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || AbilityDamage.fixed(e) || e.damage() <= 0D
        || !(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(p) <= 0 || !heavyHit(p, target, e) || !throwable(p, target) || cooling(target)) {
      return;
    }
    HunterBloodTrail trail = PairAbility.owned(HunterBloodTrail.ID, HunterBloodTrail.class);
    if (!HunterKit.trailed(p, target) && (trail == null || !trail.bleeding(p, target))) {
      return;
    }
    fire(p, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    PlayerRef p = use.player();
    Vec3 facing = p.location().direction().withY(0D);
    if (e == null || target == null || facing.lengthSquared() < HORIZONTAL_EPSILON) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    boolean player = target instanceof PlayerRef;
    boolean big = !player && TargetRules.isBoss(target, c.bigHealth);
    double blocks = player ? c.playerThrow : big ? c.bigThrow : byLevel(c.throwByLevel, use.level());
    double impact = e.damage() * byLevel(c.impactShareByLevel, use.level());
    if (player) {
      impact = Math.min(c.playerCap, impact);
    }
    Throw thrown = new Throw(facing.normalize(), blocks, impact, use.level(), player, big);
    long cooldown = c.perTargetCooldownTicks * 50L;
    thrownUntil.put(target.uuid(), AdaptApi.clock().millis() + cooldown);
    HudStatus.cooldown(p, this, cooldown);
    AdaptApi.scheduler().runEntity(target, () -> hurl(p, target, thrown));
    return Outcome.QUIET;
  }

  /** The launch speed that carries a creature about {@code blocks} along the ground before drag stops it. */
  double launchSpeed(double blocks) {
    return Math.max(0D, blocks) * getConfig().speedPerBlock;
  }

  private void hurl(PlayerRef p, LivingRef target, Throw thrown) {
    if (!target.isValid() || target.isDead()) {
      return;
    }
    Config c = getConfig();
    Vec3 launch = thrown.heading().multiply(launchSpeed(thrown.blocks()));
    target.setVelocity(new Vec3(launch.x(), Math.max(target.velocity().y(), c.lift), launch.z()));
    Loc from = target.location();
    cue(from.add(0D, target.height() * 0.5D, 0D), new FxCue(CUE, KineticsKit.args(this).integer("phase", 0)
            .vector("direction", thrown.heading()).number("blocks", thrown.blocks()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.HUNTER_BLOOD, 5, 0.25D, 0.6F));
    AtomicInteger age = new AtomicInteger();
    AtomicReference<TaskHandle> handle = new AtomicReference<>();
    handle.set(AdaptApi.scheduler().repeatEntity(target, () -> {
      int tick = age.incrementAndGet();
      if (!isRuntimeRegistered() || !target.isValid() || target.isDead() || tick > c.watchTicks
          || target.location().position().subtract(from.position()).withY(0D).length() > thrown.blocks() + c.reach) {
        stop(handle);
        return;
      }
      Vec3 moving = target.velocity().withY(0D);
      Vec3 heading = moving.lengthSquared() > HORIZONTAL_EPSILON ? moving.normalize() : thrown.heading();
      BlockRef wall = wallAhead(target, heading);
      LivingRef struck = wall == null && !thrown.big() ? creatureAhead(p, target, heading) : null;
      if (wall != null || struck != null) {
        stop(handle);
        impact(p, target, thrown, wall, struck, heading);
        return;
      }
      if (tick > c.settleTicks && target.isOnGround() && moving.lengthSquared() < HORIZONTAL_EPSILON) {
        stop(handle);
      }
    }, 1L, 1L, () -> stop(handle)));
  }

  private void impact(PlayerRef p, LivingRef target, Throw thrown, @Nullable BlockRef wall, @Nullable LivingRef struck,
                      Vec3 heading) {
    Config c = getConfig();
    if (TargetRules.harmable(this, p, target)) {
      AbilityDamage.deal(target, thrown.impact(), p);
      if (!thrown.player()) {
        pin.pin(p, target, byLevel(c.pinTicksByLevel, thrown.level()), c.pinTier);
      }
    }
    if (struck != null) {
      AdaptApi.scheduler().runEntity(struck, () -> {
        if (struck.isValid() && !struck.isDead()) {
          AbilityDamage.deal(struck, thrown.impact() * c.struckShare, p);
          Roots.daze(this, struck, c.knockdownTicks, p);
        }
      });
    }
    addStat(p, "kinetics.brought-to-bay.impacts", 1);
    Loc at = target.location().add(heading.x() * target.width() * 0.5D, target.height() * 0.5D, heading.z() * target.width() * 0.5D);
    Id block = wall == null ? KineticsKit.ground(target).type() : wall.type();
    cue(at, new FxCue(CUE, KineticsKit.args(this).integer("phase", 1).id("block", block).flag("wall", wall != null)
            .vector("direction", heading).integer("pin", thrown.player() ? 0 : byLevel(c.pinTicksByLevel, thrown.level()))
            .build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          fx.particle(Particles.blockCrack((wall == null ? KineticsKit.ground(target) : wall).state()), 12, 0D, 0D, 0D,
              0.3D, 0.1D).sound(SMASH_GROUND, 0.8F, 0.9F).sound(HURT_THUD, 0.5F, 0.6F);
          if (!thrown.player()) {
            fx.particle(Particles.CRIT, 8, 0D, -target.height() * 0.5D, 0D, target.width() * 0.6D, 0.02D);
          }
        });
  }

  /** The solid block the creature's leading face meets this tick, at the feet or the body, else null. */
  private @Nullable BlockRef wallAhead(LivingRef target, Vec3 heading) {
    double reach = target.width() * 0.5D + getConfig().reach;
    Loc ahead = target.location().add(heading.x() * reach, 0.1D, heading.z() * reach);
    BlockRef feet = target.world().blockAt(ahead);
    if (feet.isSolid()) {
      return feet;
    }
    BlockRef body = feet.relative(0, 1, 0);
    return target.height() > 1D && body.isSolid() ? body : null;
  }

  /** The nearest creature the thrown one runs into this tick, never a pet, golem, mount or the thrower. */
  private @Nullable LivingRef creatureAhead(PlayerRef p, LivingRef target, Vec3 heading) {
    Config c = getConfig();
    Box front = target.boundingBox().shift(heading.x() * c.reach, 0D, heading.z() * c.reach);
    for (LivingRef other : KineticsKit.foes(this, p, target.location(), c.contactRadius + target.width(), KineticsKit.MAX_CREATURES)) {
      if (!other.uuid().equals(target.uuid()) && !(other instanceof PlayerRef) && other.tameOwner() == null && !TargetRules.claimed(other)
          && TargetRules.harmable(this, p, other) && other.boundingBox().overlaps(front.expand(c.contactRadius * 0.5D))) {
        return other;
      }
    }
    return null;
  }

  /** A mace smash, or a spear hit at a run. */
  private boolean heavyHit(PlayerRef p, LivingRef target, EntityDamageByEntityEvent e) {
    if (ItemKinds.isMace(p.inventory().mainHand())) {
      Smashed smashed = smashes.remove(p.uuid());
      return MACE_SMASH.equals(e.damageType()) || (smashed != null && smashed.target().equals(target.uuid())
          && AdaptApi.clock().tick() - smashed.tick() <= 1L);
    }
    return ItemKinds.isSpear(p.inventory().mainHand()) && KineticsKit.speed(runs, p) >= getConfig().minRunSpeed;
  }

  /** Players and wild creatures; pets, golems, mounts and named or claimed creatures are never thrown. */
  private boolean throwable(PlayerRef p, LivingRef target) {
    if (target instanceof PlayerRef other) {
      return !other.uuid().equals(p.uuid()) && TargetRules.harmable(this, p, target);
    }
    return target.tameOwner() == null && !TargetRules.claimed(target) && TargetRules.harmable(this, p, target);
  }

  private boolean cooling(LivingRef target) {
    Long until = thrownUntil.get(target.uuid());
    if (until == null) {
      return false;
    }
    if (until <= AdaptApi.clock().millis()) {
      thrownUntil.remove(target.uuid(), until);
      return false;
    }
    return true;
  }

  private static void stop(AtomicReference<TaskHandle> handle) {
    TaskHandle task = handle.get();
    if (task != null) {
      task.cancel();
    }
  }

  private record Smashed(UUID target, long tick) {
  }

  /** One throw: the swing's heading, how far, the impact it carries, the level and what kind of creature it is. */
  private record Throw(Vec3 heading, double blocks, double impact, int level, boolean player, boolean big) {
  }

  @ConfigDescription("Smashes and running spear hits on prey leaving your Blood Trail hurl it; a wall or another creature in the way hurts and pins it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far a creature is thrown at levels 1, 2 and 3, in blocks.", impact = "Higher values reach walls from farther away.")
    double[] throwByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Impact damage as a share of the throwing hit at levels 1, 2 and 3.", impact = "Higher values make the impact hit harder.")
    double[] impactShareByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Time a creature that hits something stays pinned at levels 1, 2 and 3, in ticks.", impact = "Higher values hold it longer.")
    int[] pinTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Slowness amplifier of the pin, as Impale Pin's top tier.", impact = "Higher values slow pinned creatures more.")
    int pinTier = 2;
    @ConfigDoc(value = "Share of the impact a creature the thrown one runs into takes.", impact = "Higher values hurt the packmate more.")
    double struckShare = 0.5D;
    @ConfigDoc(value = "Time a struck mob is knocked down, in ticks.", impact = "Higher values keep it down longer.")
    int knockdownTicks = 10;
    @ConfigDoc(value = "Max health above which a creature counts as big and is thrown only the big distance.", impact = "Lower values treat more creatures as big.")
    double bigHealth = 100D;
    @ConfigDoc(value = "How far a boss or big creature is thrown, in blocks; it takes the impact only from a wall.", impact = "Higher values move big creatures farther.")
    double bigThrow = 2D;
    @ConfigDoc(value = "How far a player is thrown, in blocks.", impact = "Higher values throw players farther.")
    double playerThrow = 3D;
    @ConfigDoc(value = "Most impact damage a player takes.", impact = "Higher values make the throw stronger in PvP.")
    double playerCap = 6D;
    @ConfigDoc(value = "Time before the same creature can be thrown again, in ticks.", impact = "Higher values make the throw rarer on one target.")
    int perTargetCooldownTicks = 120;
    @ConfigDoc(value = "Launch speed per block of throw, in blocks per tick.", impact = "Higher values throw farther for the same setting.")
    double speedPerBlock = 0.17D;
    @ConfigDoc(value = "Upward speed of the throw, in blocks per tick.", impact = "Higher values loft the creature more.")
    double lift = 0.3D;
    @ConfigDoc(value = "Ticks the thrown creature is watched for an impact.", impact = "Higher values catch impacts later in the flight.")
    int watchTicks = 20;
    @ConfigDoc(value = "Ticks before a creature that has stopped on the ground ends its flight.", impact = "Higher values watch a sliding creature longer.")
    int settleTicks = 3;
    @ConfigDoc(value = "How far ahead of the creature's face a wall counts as hit, in blocks.", impact = "Higher values register impacts earlier.")
    double reach = 0.3D;
    @ConfigDoc(value = "Distance at which the thrown creature strikes another, in blocks.", impact = "Higher values strike packmates more easily.")
    double contactRadius = 0.8D;
    @ConfigDoc(value = "Least run speed for a spear hit to count, in blocks per tick.", impact = "Higher values need a faster run.")
    double minRunSpeed = 0.12D;
  }
}
