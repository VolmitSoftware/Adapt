package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.MountImpulse;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/**
 * Agility leading Taming, first ability: sprint-jumping or falling onto your own saddled mount drops you straight
 * into the saddle with no fall damage, and the mount takes off with a short burst of Speed.
 */
public final class SaddleDrop extends PairAbility<SaddleDrop.Config> {
  private static final Id CUE_SADDLE = Id.adapt("agility/saddle_drop");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Set<Id> UNOWNED_MOUNTS = Set.of(Id.minecraft("pig"), Id.minecraft("strider"));

  private final Map<UUID, Reserve> reserves = playerState();

  private record Reserve(int spent, long next) {
  }

  public SaddleDrop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedAmplifierByLevel, level) + 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().speedTicksByLevel, level) * 50L, 0), 2);
    statLore(v, byLevel(getConfig().dashCharges, level), 3);
    statLore(v, Format.duration(getConfig().refillTicks * 50L, 0), 4);
  }

  private static boolean riding(PlayerRef rider, LivingRef mount) {
    return mount.has(EntityTrait.VEHICLE) && !mount.equipment(EquipmentSlot.SADDLE).isEmpty()
        && rider.uuid().equals(mount.tameOwner()) && !mount.passengers().isEmpty()
        && rider.uuid().equals(mount.passengers().getFirst().uuid());
  }

  /** The mounted pool is separate from Skyrunner. Changing saddles cannot refill it. */
  @Handle(priority = EventPriority.HIGH)
  public void dash(PlayerSwapHandItemsEvent e) {
    PlayerRef rider = e.player();
    if (e.isCancelled() || !(rider.vehicle() instanceof LivingRef mount) || !riding(rider, mount)) {
      return;
    }
    int level = getActiveLevel(rider);
    if (level <= 0) {
      return;
    }
    long now = AgilityMoves.now();
    long refill = Math.max(1L, getConfig().refillTicks);
    Reserve previous = reserves.getOrDefault(rider.uuid(), new Reserve(0, now + refill));
    long gained = Math.max(0L, 1L + Math.floorDiv(now - previous.next(), refill));
    int spent = (int) Math.max(0L, previous.spent() - gained);
    Vec3 forward = rider.location().direction().withY(0D);
    if (spent >= byLevel(getConfig().dashCharges, level) || forward.lengthSquared() < 0.01D) {
      return;
    }
    Vec3 direction = forward.normalize();
    Loc nose = mount.location().add(0D, mount.height() * 0.6D, 0D);
    double speed = byLevel(getConfig().dashSpeed, level);
    if (mount.world().rayTraceBlockHit(nose.position(), direction, speed + mount.width() * 0.5D, false) != null) {
      return;
    }
    e.setCancelled(true);
    reserves.put(rider.uuid(), new Reserve(spent + 1, spent == 0 ? now + refill : previous.next() + gained * refill));
    MountImpulse.apply(rider, mount, (Vec3 motion) -> direction.multiply(speed).withY(Math.max(motion.y(), getConfig().dashLift)));
    mount.addEffect(EffectInstance.of(SPEED, (int) byLevel(getConfig().speedTicksByLevel, level),
        byLevel(getConfig().speedAmplifierByLevel, level)));
    cue(mount.location(), AgilityMoves.cue(CUE_SADDLE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, rider,
        (FxEmitter fx) -> fx.burst(Particles.CLOUD, 6, 0.4D).sound(Sounds.ENTITY_HORSE_GALLOP, 0.6F, 1.15F));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void cushion(EntityDamageEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.FALL || !(e.entity() instanceof LivingRef mount)
        || mount.passengers().isEmpty() || !(mount.passengers().getFirst() instanceof PlayerRef rider)
        || !riding(rider, mount) || getActiveLevel(rider) <= 0) {
      return;
    }
    Untouchable guard = AgilityMoves.untouchable();
    int level = AgilityMoves.level(guard, rider);
    if (guard != null && level > 0 && Math.max(mount.fallDistance(), e.damage() + 3D) <= guard.getMaxRolledFall(level)) {
      e.setCancelled(true);
      rider.setFallDistance(0F);
      mount.setFallDistance(0F);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (player.isOnGround() || player.vehicle() != null) {
      return;
    }
    boolean falling = player.fallDistance() >= getConfig().minFallBlocks && player.velocity().y() < 0D;
    Vec3 run = player.movement();
    boolean sprintJump = !falling && player.isSprinting() && Math.hypot(run.x(), run.z()) >= getConfig().minRunSpeed;
    if ((!falling && !sprintJump) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef mount = mountBelow(player, sprintJump ? run : null);
    if (mount != null) {
      fire(player, mount, mount.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef mount)) {
      return Outcome.MISSED;
    }
    MotionPort motion = MotionLedger.port();
    if (!(motion.available() ? motion.mount(player, mount) : mount.addPassenger(player))) {
      return Outcome.MISSED;
    }
    player.setFallDistance(0F);
    mount.setFallDistance(0F);
    int ticks = (int) byLevel(getConfig().speedTicksByLevel, use.level());
    mount.addEffect(EffectInstance.of(SPEED, ticks, byLevel(getConfig().speedAmplifierByLevel, use.level())));
    AccentPort.current().play(mount, AccentPort.Accent.REAR);
    BlockStateRef floor = mount.world().blockAt(mount.location()).relative(BlockFace.DOWN).state();
    Vec3 facing = mount.location().direction().withY(0D);
    Vec3 back = facing.lengthSquared() > 1.0E-4D ? facing.normalize().multiply(-0.4D) : Vec3.ZERO;
    cue(mount, new FxCue(CUE_SADDLE, AgilityMoves.args(this).id("mount", mount.type()).id("floor", floor.type())
        .number("height", mount.height()).number("width", mount.width()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.particle(Particles.blockCrack(floor), 8, back.x(), 0.05D, back.z(), 0.3D, 0.08D);
          Optional<Id> saddle = SpeciesSounds.of(mount.type(), SpeciesSounds.Voice.SADDLE);
          fx.sound(saddle.orElse(Sounds.ITEM_ARMOR_EQUIP_LEATHER), saddle.isPresent() ? 0.7F : 0.6F, 1F);
          if (saddle.isPresent() && saddle.get().equals(Sounds.ENTITY_HORSE_SADDLE)) {
            fx.sound(Sounds.ENTITY_HORSE_GALLOP, 0.5F, 1F);
          } else {
            SpeciesSounds.of(mount.type(), SpeciesSounds.Voice.STEP).ifPresent((Id step) -> fx.sound(step, 0.6F, 1F));
          }
        });
    return Outcome.lasting(mount, ticks);
  }

  /**
   * A saddled, unridden mount of the player's under their feet, or null. A sprint jump, given as its {@code run},
   * reaches further and takes a mount only ahead of the run, so running past or beside one does not seat you.
   */
  private @Nullable LivingRef mountBelow(PlayerRef player, @Nullable Vec3 run) {
    boolean sprintJump = run != null;
    double reach = sprintJump ? getConfig().reachBlocks : 1D;
    double lowest = sprintJump ? -0.6D : -0.5D;
    double highest = getConfig().catchBlocks;
    Loc at = player.location();
    for (EntityRef nearby : player.nearbyEntities(reach, highest + 3D, reach)) {
      if (!(nearby instanceof LivingRef living) || nearby instanceof PlayerRef || !nearby.has(EntityTrait.VEHICLE)
          || !nearby.passengers().isEmpty() || living.equipment(EquipmentSlot.SADDLE).isEmpty()) {
        continue;
      }
      double above = at.y() - (nearby.location().y() + nearby.height());
      boolean owned = player.uuid().equals(nearby.tameOwner()) || UNOWNED_MOUNTS.contains(nearby.type());
      if (owned && above >= lowest && above <= highest && (run == null || ahead(player, run, nearby.location()))) {
        return living;
      }
    }
    return null;
  }

  /** Whether {@code mount} lies within the facing cone of the player's horizontal run. */
  private boolean ahead(PlayerRef player, Vec3 run, Loc mount) {
    double dx = mount.x() - player.location().x();
    double dz = mount.z() - player.location().z();
    double toMount = Math.hypot(dx, dz);
    if (toMount < 1.0E-6D) {
      return true;
    }
    double speed = Math.hypot(run.x(), run.z());
    return ((run.x() * dx) + (run.z() * dz)) / (speed * toMount) >= getConfig().facingDot;
  }

  @ConfigDescription("Sprint-jumping or falling onto your own saddled mount lands you in the saddle, and the mount takes off with Speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed amplifier given to the mount at levels 1, 2 and 3, 0 for Speed I.", impact = "Higher values launch the mount faster.")
    int[] speedAmplifierByLevel = {0, 1, 1};
    @ConfigDoc(value = "Ticks of Speed given to the mount at levels 1, 2 and 3.", impact = "Higher values keep the burst longer.")
    long[] speedTicksByLevel = {60L, 80L, 100L};
    @ConfigDoc(value = "Least fall, in blocks, that drops you into the saddle.", impact = "Higher values need a longer drop.")
    double minFallBlocks = 2D;
    @ConfigDoc(value = "Highest above the mount's back you can be and still be caught, in blocks.", impact = "Higher values catch you from further up.")
    double catchBlocks = 1.5D;
    @ConfigDoc(value = "Farthest a sprint jump reaches to a mount ahead, in blocks.", impact = "Higher values seat you from further away.")
    double reachBlocks = 1.5D;
    @ConfigDoc(value = "Least horizontal speed, in blocks per tick, that counts as a sprint jump.", impact = "Higher values need a faster run.")
    double minRunSpeed = 0.15D;
    @ConfigDoc(value = "How squarely the run must point at the mount, from 0 for anywhere ahead to 1 for straight at it.", impact = "Higher values need a straighter run.")
    double facingDot = 0.5D;

    @ConfigDoc(value = "Mounted charges at each level.", impact = "Higher values allow more dashes in a row.")
    int[] dashCharges = {2, 3, 3};
    @ConfigDoc(value = "Ticks to refill one mounted charge.", impact = "Higher values space dashes farther apart.")
    long refillTicks = 80L;
    @ConfigDoc(value = "Mounted dash speed in blocks per tick at each level.", impact = "Higher values travel farther.")
    double[] dashSpeed = {1.1D, 1.3D, 1.5D};
    @ConfigDoc(value = "Small vertical lift on a mounted dash.", impact = "Higher values clear higher obstacles.")
    double dashLift = 0.32D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
