package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.golemancy.GolemIronFrame;
import art.arcane.adapt.content.adaptation.taming.TamingMountedTactics;
import art.arcane.adapt.content.adaptation.taming.TamingPreferences;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Taming leading Golemancy, second ability: right-click an iron golem of yours with a saddle to ride it. The golem is
 * steered directly by the rider's movement keys at a share of a horse's speed, steps up 1.5 blocks, and throws every
 * hostile creature it runs into as its own attack does. Alpha lends Mounted Tactics at its top level from the saddle.
 */
public final class IronSteed extends PairAbility<IronSteed.Config> {
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final Id SADDLE = Id.minecraft("saddle");
  private static final String STEP_SLOT = "iron_steed_step";
  private static final long GRANT_REFRESH_TICKS = 20L;
  private static final long PATH_TICKS = 5L;
  private static final long STRIDE_TICKS = 8L;
  private static final double STRIDE_MIN_BLOCKS = 0.15D;

  private final Map<UUID, Ride> rides = new ConcurrentHashMap<>();
  private final Map<UUID, Long> trampled = new ConcurrentHashMap<>();

  /** One rider on one golem, from the saddle to the dismount. */
  private static final class Ride {
    final PlayerRef rider;
    final MobRef golem;
    TaskHandle task;
    long age;
    boolean granted;
    Vec3 lastStride;

    Ride(PlayerRef rider, MobRef golem) {
      this.rider = rider;
      this.golem = golem;
      this.lastStride = golem.location().position();
    }
  }

  public IronSteed(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
    requires(GolemIronFrame.ID, Alpha.ID);
    MotionLedger.onReset(this, (IronSteed self, PlayerRef player) -> {
      Ride ride = self.rides.get(player.uuid());
      if (ride != null) {
        ride.granted = false;
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().trampleCooldownMillis, 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    for (UUID rider : rides.keySet()) {
      end(rider);
    }
    trampled.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !SADDLE.equals(player.inventory().mainHand().type()) || !(e.clicked() instanceof MobRef golem)
        || !owns(player, golem) || player.vehicle() != null || getActiveLevel(player) <= 0 || !requirementsMet(player)
        || !canInteract(player, golem.location())) {
      return;
    }
    e.setCancelled(true);
    if (golem.addPassenger(player)) {
      begin(player, golem);
      cue(golem, new FxCue(TamingDeclarations.CUE_STEED_MOUNT, FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.particle(Particles.WAX_OFF, 3, 0D, golem.height() * 0.62D, 0D, 0.3D, 0D)
              .chord(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.6F, 0.9F, Sounds.ENTITY_IRON_GOLEM_STEP, 0.5F, 1F));
    }
  }

  private void begin(PlayerRef player, MobRef golem) {
    end(player.uuid());
    Ride ride = new Ride(player, golem);
    rides.put(player.uuid(), ride);
    if (golem.hasAttribute(Attributes.STEP_HEIGHT)) {
      double base = golem.attributeValue(Attributes.STEP_HEIGHT);
      double lift = getConfig().stepHeight - (Double.isNaN(base) ? 0D : base);
      if (lift > 0D) {
        AdaptAttributeService.get().apply(golem, getId().toString(), STEP_SLOT, Attributes.STEP_HEIGHT, lift, AttributeOperation.ADD_VALUE);
      }
    }
    ride.task = AdaptApi.scheduler().repeatEntity(golem, () -> {
      if (!step(ride)) {
        end(player.uuid());
      }
    }, 1L, 1L, () -> end(player.uuid()));
  }

  private void end(UUID rider) {
    Ride ride = rides.remove(rider);
    if (ride == null) {
      return;
    }
    TaskHandle task = ride.task;
    if (task != null) {
      task.cancel();
    }
    MotionPort motion = MotionLedger.port();
    if (motion.available()) {
      motion.revoke(ride.rider, TamingDeclarations.KERNEL_STEED);
    }
    AdaptAttributeService.get().remove(ride.golem, getId().toString(), STEP_SLOT, Attributes.STEP_HEIGHT);
    if (ride.golem.isValid()) {
      ride.golem.stopPathing();
    }
  }

  /** One tick of a ride; false once the ride is over. */
  private boolean step(Ride ride) {
    PlayerRef rider = ride.rider;
    MobRef golem = ride.golem;
    int level = getActiveLevel(rider);
    if (!rider.isOnline() || rider.isDead() || !golem.isValid() || golem.isDead() || level <= 0
        || rider.vehicle() == null || !rider.vehicle().uuid().equals(golem.uuid())) {
      return false;
    }
    ride.age++;
    double speed = byLevel(getConfig().speedByLevel, level);
    steer(ride, level, speed);
    if (ride.age % STRIDE_TICKS == 0) {
      stride(ride);
    }
    sweep(ride);
    return true;
  }

  /** The kernel steers where movement is predicted; elsewhere the golem is walked along the rider's look. */
  private void steer(Ride ride, int level, double speed) {
    MotionPort motion = MotionLedger.port();
    if (motion.available()) {
      if (!ride.granted || ride.age % GRANT_REFRESH_TICKS == 0) {
        motion.grant(ride.rider, TamingDeclarations.KERNEL_STEED,
            new MotionTuning(level, Map.of("speed", getConfig().horseBlocksPerTick * speed)));
        ride.granted = true;
      }
      return;
    }
    if (ride.age % PATH_TICKS != 0) {
      return;
    }
    Vec3 look = ride.rider.location().direction().withY(0);
    if (look.lengthSquared() < 1.0E-4D || ride.rider.isSneaking()) {
      ride.golem.stopPathing();
      return;
    }
    Vec3 ahead = look.normalize().multiply(getConfig().pathStride);
    Loc goal = ride.golem.location().add(ahead.x(), 0D, ahead.z());
    ride.golem.pathTo(goal, getConfig().horsePathSpeed * speed);
  }

  /** A footfall at the golem's feet each few ticks it covers ground. */
  private void stride(Ride ride) {
    Vec3 now = ride.golem.location().position();
    Vec3 moved = now.subtract(ride.lastStride).withY(0D);
    ride.lastStride = now;
    if (moved.lengthSquared() < STRIDE_MIN_BLOCKS * STRIDE_MIN_BLOCKS) {
      return;
    }
    cue(ride.golem.location(), new FxCue(TamingDeclarations.CUE_STEED_TRAMPLE, FxArgs.builder().text("kind", "stride")
            .vector("direction", moved).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, ride.rider,
        (FxEmitter fallback) -> fallback.sound(Sounds.ENTITY_IRON_GOLEM_STEP, getConfig().strideVolume, 0.9F));
  }

  /** One forward box in front of the golem; each hostile creature in it is handed to the trample once per gate. */
  private void sweep(Ride ride) {
    MobRef golem = ride.golem;
    Loc at = golem.location();
    Vec3 heading = at.direction().withY(0D);
    if (heading.lengthSquared() < 1.0E-4D) {
      return;
    }
    Vec3 forward = heading.normalize();
    double reach = getConfig().trampleReach;
    double half = (golem.width() * 0.5D) + (reach * 0.5D);
    Vec3 center = at.position().add(forward.multiply((golem.width() * 0.5D) + (reach * 0.5D))).add(0D, golem.height() * 0.5D, 0D);
    long now = AdaptApi.clock().millis();
    for (EntityRef entity : at.world().entitiesIn(Box.around(center, half, (golem.height() * 0.5D) + getConfig().trampleLeeway, half),
        (EntityRef candidate) -> candidate instanceof LivingRef living && !(candidate instanceof PlayerRef) && living.has(EntityTrait.ENEMY))) {
      LivingRef target = (LivingRef) entity;
      Long last = trampled.get(target.uuid());
      if (target.isDead() || target.uuid().equals(golem.uuid()) || (last != null && now - last < getConfig().trampleCooldownMillis)) {
        continue;
      }
      trampled.put(target.uuid(), now);
      fire(ride.rider, target, target.location(), Mutations.farmed(ride.rider, target), golem);
    }
    if (trampled.size() > getConfig().gateCap) {
      trampled.values().removeIf((Long marked) -> now - marked >= getConfig().trampleCooldownMillis);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef golem = context(MobRef.class);
    LivingRef target = use.target();
    PlayerRef rider = use.player();
    if (golem == null || target == null || target instanceof PlayerRef || !owns(rider, golem)
        || !TargetRules.harmable(this, rider, target) || TargetRules.claimed(target)) {
      return Outcome.MISSED;
    }
    double attack = golem.attributeValue(Attributes.ATTACK_DAMAGE);
    double base = Double.isNaN(attack) || attack <= 0D ? getConfig().fallbackAttack : attack;
    double damage = (base * 0.5D) + ThreadLocalRandom.current().nextInt(Math.max(1, (int) base));
    Vec3 heading = golem.location().direction().withY(0D);
    Vec3 push = heading.lengthSquared() < 1.0E-4D ? Vec3.ZERO : heading.normalize().multiply(getConfig().pushForward);
    AbilityDamage.deal(target, damage, rider);
    target.setVelocity(target.velocity().add(push).withY(getConfig().lift));
    Id ground = golem.location().world().blockAt(golem.location().add(0, -0.2D, 0)).type();
    cue(target.location(), new FxCue(TamingDeclarations.CUE_STEED_TRAMPLE, FxArgs.builder().text("kind", "hit")
            .vector("direction", push).id("block", ground).build()), FxPriority.COMBAT, FxKind.AESTHETIC, rider,
        (FxEmitter fallback) -> fallback.particle(GuardFx.crack(ground), 8, 0D, 0.5D, 0D, 0.3D, 0.1D)
            .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.8F, 1F));
    addStat(rider, "taming.iron-steed.trampled", 1);
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef rider) || !(rider.vehicle() instanceof MobRef golem)
        || !owns(rider, golem) || getActiveLevel(rider) <= 0 || AbilityDamage.fixed(e)) {
      return;
    }
    TamingMountedTactics tactics = tactics(rider);
    int level = tactics == null ? 0 : tacticsLevel(tactics, rider);
    if (level > 0 && canDamageTarget(rider, e.entity())) {
      e.setDamage(e.damage() * (1D + tactics.getMountedDamageBonus(level)));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof MobRef golem) || !IRON_GOLEM.equals(golem.type())) {
      return;
    }
    for (EntityRef passenger : golem.passengers()) {
      if (passenger instanceof PlayerRef rider && owns(rider, golem) && getActiveLevel(rider) > 0) {
        TamingMountedTactics tactics = tactics(rider);
        int level = tactics == null ? 0 : tacticsLevel(tactics, rider);
        if (level > 0) {
          e.setDamage(e.damage() * (1D - tactics.getMountedDamageReduction(level)));
        }
        return;
      }
    }
  }

  private static TamingMountedTactics tactics(PlayerRef rider) {
    TamingMountedTactics tactics = owned(TamingMountedTactics.ID, TamingMountedTactics.class);
    return tactics != null && tactics.isEnabled() && tactics.preferenceEnabled(rider, TamingPreferences.COMBAT) ? tactics : null;
  }

  /** Mounted Tactics at its top level while Alpha works for the rider. */
  private static int tacticsLevel(TamingMountedTactics tactics, PlayerRef rider) {
    return PetEvents.level(Alpha.ID, rider) > 0 ? tactics.getMaxLevel() : 0;
  }

  private static boolean owns(PlayerRef player, MobRef golem) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    return IRON_GOLEM.equals(golem.type()) && registry.isPresent()
        && registry.get().ownerOf(golem).map(player.uuid()::equals).orElse(false);
  }

  @ConfigDescription("Ride a saddled iron golem you own, steer it directly, and it throws the hostile creatures it runs into.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Riding speed as a share of a horse's at levels 1, 2 and 3. 0.9 is 90%.", impact = "Higher values ride faster.")
    double[] speedByLevel = {0.9D, 1.05D, 1.2D};
    @ConfigDoc(value = "A horse's walking speed in blocks per tick.", impact = "Higher values ride faster at every level.")
    double horseBlocksPerTick = 0.485D;
    @ConfigDoc(value = "A horse's walking speed in the golem's path speed units, used where movement is not predicted.", impact = "Higher values ride faster there.")
    double horsePathSpeed = 1.6D;
    @ConfigDoc(value = "Blocks ahead the golem walks toward each step where movement is not predicted.", impact = "Higher values steer more smoothly there.")
    double pathStride = 4D;
    @ConfigDoc(value = "Height in blocks the golem steps up while ridden.", impact = "Higher values climb taller ledges.")
    double stepHeight = 1.5D;
    @ConfigDoc(value = "Minimum milliseconds between tramples of the same creature.", impact = "Higher values trample the same creature less often.")
    long trampleCooldownMillis = 2_000L;
    @ConfigDoc(value = "How far in front of the golem it tramples, in blocks.", impact = "Higher values reach farther ahead.")
    double trampleReach = 1D;
    @ConfigDoc(value = "Blocks above and below the golem's body that the trample box also reaches.", impact = "Higher values hit creatures standing on steps and slopes.")
    double trampleLeeway = 0.25D;
    @ConfigDoc(value = "Attack damage assumed for a golem that reports none; the throw deals half of it plus up to all of it.", impact = "Higher values hit harder.")
    double fallbackAttack = 15D;
    @ConfigDoc(value = "Horizontal push of a trampled creature, in blocks per tick.", impact = "Higher values throw creatures farther.")
    double pushForward = 0.5D;
    @ConfigDoc(value = "Upward speed of a trampled creature, in blocks per tick.", impact = "Higher values throw creatures higher.")
    double lift = 0.5D;
    @ConfigDoc(value = "Volume of each footfall.", impact = "Higher values make the steps louder.")
    float strideVolume = 0.9F;
    @ConfigDoc(value = "Trample entries kept before expired ones are dropped.", impact = "Higher values keep more history.")
    int gateCap = 256;
  }
}
