package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.content.adaptation.kinetics.KineticsHeavyFrame;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Hunter, second ability: brace with a mace while looking at a creature, then jump, and you leap in an
 * arc that lands on it as a smash. The leap never deals you fall damage.
 */
public final class Pounce extends PairAbility<Pounce.Config> {
  static final Id CUE = Id.adapt("kinetics/pounce");
  private static final Id LEAP_SOUND = Id.minecraft("entity.goat.long_jump");
  private static final Id SMASH_HEAVY = Id.minecraft("item.mace.smash_ground_heavy");
  private static final double RAY_SIZE = 0.3D;
  private final Map<UUID, Long> sneakSince = playerState();
  private final Map<UUID, Leap> leaps = playerState();
  private final Map<UUID, UUID> armed = playerState();

  public Pounce(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ocelot_spawn_egg"));
    requires(KineticsHeavyFrame.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().minFallByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  /** The brace timer starts with the sneak; a held brace shows the line to the creature it would leap at. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    if (!e.isSneaking()) {
      sneakSince.remove(p.uuid());
      return;
    }
    if (getActiveLevel(p) <= 0 || !ItemKinds.isMace(p.inventory().mainHand())) {
      return;
    }
    long started = AdaptApi.clock().tick();
    sneakSince.put(p.uuid(), started);
    AdaptApi.scheduler().runEntity(p, () -> aim(p, started), getConfig().braceTicks);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    if (level <= 0 || leaps.containsKey(p.uuid()) || !bracedLongEnough(p)) {
      return;
    }
    LivingRef prey = prey(p, level);
    if (prey != null) {
      fire(p, prey, prey.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef prey = use.target();
    if (prey == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    double minFall = byLevel(c.minFallByLevel, use.level());
    boolean launched = KineticsKit.arcTo(this, p, () -> prey.isValid() && !prey.isDead() ? prey.location() : null,
        minFall, c.steer, (Loc at) -> allows(ProtectionCheck.REGION, p, at, null));
    if (!launched) {
      return Outcome.MISSED;
    }
    FallGuard.arm(p, this, c.guardMillis, true);
    sneakSince.remove(p.uuid());
    leaps.put(p.uuid(), new Leap(prey.uuid(), use.level(), AdaptApi.clock().tick()));
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    Loc feet = p.location();
    cue(feet, new FxCue(CUE, KineticsKit.args(this).integer("phase", 1)
            .id("block", KineticsKit.ground(p).type()).vector("direction", p.velocity()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(KineticsKit.ground(p).state()), 10, 0D, 0.1D, 0D, 0.4D, 0.1D)
            .dustBurst(SkillMaterial.HUNTER_HIDE, 5, 0.4D, 0.8F)
            .sound(LEAP_SOUND, 0.9F, 0.9F));
    return Outcome.QUIET;
  }

  /** Paper and the mod loaders: raise the fall before vanilla scores the landing blow. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrePlayerAttackEntityEvent e) {
    if (e.willAttack() && e.attacked() instanceof LivingRef target) {
      request(e.player(), target);
    }
  }

  /** Spigot posts no pre-attack event: MaceSmash adds the missing smash to this hit at HIGH instead. */
  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef p
        && e.entity() instanceof LivingRef target && !target.uuid().equals(armed.get(p.uuid()))) {
      request(p, target);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void landed(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    UUID smashed = armed.get(p.uuid());
    if (smashed == null || !smashed.equals(target.uuid())) {
      return;
    }
    armed.remove(p.uuid());
    leaps.remove(p.uuid());
    if (e.isCancelled()) {
      return;
    }
    addStat(p, "kinetics.pounce.smashes", 1);
    cue(target.location(), new FxCue(CUE, KineticsKit.args(this).integer("phase", 2)
            .id("block", KineticsKit.ground(target).type()).number("radius", Math.max(1D, target.width() * 2D)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(KineticsKit.ground(target).state()), 14, 0D, 0.1D, 0D, 0.6D, 0.1D)
            .sound(SMASH_HEAVY, 1F, 0.9F));
  }

  /** The leap ends at the first landing, so the forced smash never carries to a later blow. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    Leap leap = leaps.get(p.uuid());
    if (leap != null && AdaptApi.clock().tick() - leap.tick() > 1L && (p.isOnGround() || p.isInWater() || p.isFlying())) {
      leaps.remove(p.uuid(), leap);
      armed.remove(p.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    leaps.remove(e.player().uuid());
    armed.remove(e.player().uuid());
  }

  /** Whether the player has held Heavy Frame's brace with a mace for the brace time. */
  boolean bracedLongEnough(PlayerRef p) {
    Long since = sneakSince.get(p.uuid());
    return since != null && p.isSneaking() && ItemKinds.isMace(p.inventory().mainHand()) && KineticsKit.braced(p)
        && AdaptApi.clock().tick() - since >= getConfig().braceTicks;
  }

  /** The creature in the player's sight within leap range, with a clear line to it, else null. */
  @Nullable LivingRef prey(PlayerRef p, int level) {
    double range = byLevel(getConfig().rangeByLevel, level);
    Loc eye = p.eyeLocation();
    Vec3 look = eye.direction();
    RayHit hit = p.world().rayTraceEntityHit(eye.position(), look, range, RAY_SIZE, (EntityRef candidate) ->
        candidate instanceof LivingRef living && !living.uuid().equals(p.uuid()) && !living.isDead()
            && TargetRules.harmable(this, p, living));
    if (hit == null || !(hit.entity() instanceof LivingRef prey)) {
      return null;
    }
    double distance = hit.position().subtract(eye.position()).length();
    return p.world().rayTraceBlock(eye.position(), look, distance, false) == null ? prey : null;
  }

  private void aim(PlayerRef p, long started) {
    Long since = sneakSince.get(p.uuid());
    int level = getActiveLevel(p);
    if (since == null || since != started || level <= 0 || !bracedLongEnough(p) || !readyToFire(p)) {
      return;
    }
    LivingRef prey = prey(p, level);
    if (prey == null) {
      return;
    }
    Vec3 to = prey.location().add(0D, prey.height() * 0.5D, 0D).position().subtract(p.location().position());
    cue(p.location(), new FxCue(CUE, KineticsKit.args(this).integer("phase", 0).vector("to", to).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .only(p).dustBurst(SkillMaterial.HUNTER_BLOOD, 3, 0.1D, 0.5F));
  }

  private void request(PlayerRef p, LivingRef target) {
    Leap leap = leaps.get(p.uuid());
    if (leap == null || !ItemKinds.isMace(p.inventory().mainHand()) || !TargetRules.harmable(this, p, target)) {
      return;
    }
    if (MaceSmash.forceHeight(p, byLevel(getConfig().minFallByLevel, leap.level()))) {
      armed.put(p.uuid(), target.uuid());
    }
  }

  /** A leap in flight: the creature it was aimed at, the level it was made at and the tick it left the ground. */
  private record Leap(UUID prey, int level, long tick) {
  }

  @ConfigDescription("Brace with a mace while looking at a creature, then jump to leap onto it and land as a smash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far away the creature may be at levels 1, 2 and 3, in blocks.", impact = "Higher values leap from farther away.")
    double[] rangeByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Least fall the landing counts as at levels 1, 2 and 3, in blocks.", impact = "Higher values make the landing hit harder.")
    double[] minFallByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "How far the arc is re-aimed after a creature that moves, in blocks.", impact = "Higher values make the pounce harder to dodge.")
    double steer = 3D;
    @ConfigDoc(value = "Ticks the brace must be held before a jump leaps.", impact = "Higher values make the tell longer.")
    int braceTicks = 10;
    @ConfigDoc(value = "Longest time the leap's fall guard waits for a landing, in milliseconds.", impact = "Higher values cover longer flights.")
    long guardMillis = 8_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
