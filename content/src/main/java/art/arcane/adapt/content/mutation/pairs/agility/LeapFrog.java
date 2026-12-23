package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityHighJump;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.MountImpulse;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/**
 * Agility leading Taming, third ability: a jump while riding your own mount leaps it with Skyrunner's high jump, so
 * horses, llamas and even pigs clear walls they never could. Where kernels run, the leap is the mount leap kernel on
 * the rider's client, so the mount leaves on the key press; the server answers with the rear and the cue.
 */
public final class LeapFrog extends PairAbility<LeapFrog.Config> {
  private static final Id CUE_LEAP = Id.adapt("agility/leap_frog");
  private static final Id OWNER = Id.adapt("agility/leap_frog");
  private static final long TUNE_MILLIS = 1_000L;
  private final Map<UUID, Boolean> jumpHeld = playerState();
  private final MotionGrant leap = MotionGrant.of(AgilityMotionIds.KERNEL_MOUNT_LEAP);

  /** Marks a leap the rider's client already made. */
  private Subscription moves = Subscription.NONE;

  private record Pounce(MobRef target) {
  }

  private record Predicted() {
  }

  public LeapFrog(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(Skyrunner.ID);
    setInterval(TUNE_MILLIS);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    moves = AgilityMoves.onMove((PlayerRef player, AgilityMoves.MoveKind kind) -> {
      if (kind != AgilityMoves.MoveKind.DASH || player.vehicle() != null || getActiveLevel(player) <= 0) {
        return;
      }
      Loc eye = player.eyeLocation();
      RayHit hit = player.world().rayTrace(eye.position(), eye.direction(), getConfig().commandRange, false, 0.25D,
          (EntityRef entity) -> entity instanceof MobRef && !player.uuid().equals(entity.tameOwner()));
      if (hit != null && hit.entity() instanceof MobRef target) {
        fire(player, target, target.location(), false, new Pounce(target));
      }
    });
    leap.onAct(OWNER, (PlayerRef player, MotionResult result) -> {
      EntityRef mount = player.vehicle();
      if (mount != null) {
        fire(player, mount, mount.location(), false, new Predicted());
      }
    });
  }

  @Override
  public void unregister() {
    moves.cancel();
    PackPounce.clear(this);
    leap.clear(OWNER);
    super.unregister();
  }

  @Override
  public void onTick() {
    if (!MotionGrant.live()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> tune(player));
      }
    }
  }

  /** Grants the mount leap kernel at the player's leap height and cooldown, or withdraws it. */
  private void tune(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || AgilityMoves.level(AgilityMoves.skyrunner(), player) <= 0) {
      leap.sync(player, OWNER, new MotionTuning(0, Map.of()));
      return;
    }
    double height = getConfig().baseBlocks + byLevel(getConfig().extraBlocksByLevel, level);
    leap.sync(player, OWNER, new MotionTuning(level, Map.of(
        "launch", AgilityHighJump.launchVelocity(height),
        "cooldown", (double) Math.max(1L, cooldownMillis(level) / 50L))));
    leap.arm(player, true);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraBlocksByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().packRadius, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PackPounce.bite(this, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInputEvent e) {
    PlayerRef player = e.player();
    boolean jump = e.input().jump();
    Boolean was = jumpHeld.put(player.uuid(), jump);
    if (leap.granted(player.uuid()) || !jump || Boolean.TRUE.equals(was) || getActiveLevel(player) <= 0
        || AgilityMoves.level(AgilityMoves.skyrunner(), player) <= 0) {
      return;
    }
    EntityRef mount = mount(player);
    if (mount != null && mount.isOnGround()) {
      fire(player, mount, mount.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Pounce pounce = context(Pounce.class);
    if (pounce != null) {
      return PackPounce.send(this, use.player(), pounce.target(), byLevel(getConfig().packRadius, use.level()),
          getConfig().biteBonus) ? Outcome.INSTANT : Outcome.MISSED;
    }
    EntityRef mount = use.target();
    if (mount == null) {
      return Outcome.MISSED;
    }
    if (context(Predicted.class) == null) {
      double height = getConfig().baseBlocks + byLevel(getConfig().extraBlocksByLevel, use.level());
      MountImpulse.apply(use.player(), mount, (Vec3 motion) -> motion.withY(AgilityHighJump.launchVelocity(height)));
    }
    mount.setFallDistance(0F);
    AccentPort.current().play(mount, AccentPort.Accent.REAR);
    cue(mount.location(), AgilityMoves.cue(CUE_LEAP, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .burst(Particles.CLOUD, 10, 0.5D)
        .sound(Sounds.ENTITY_HORSE_BREATHE, 0.8F, 1.4F));
    return Outcome.INSTANT;
  }

  /** The rideable entity the player sits on, or null. */
  private static @Nullable EntityRef mount(PlayerRef player) {
    for (EntityRef nearby : player.nearbyEntities(2D, 3D, 2D)) {
      if (nearby.has(EntityTrait.VEHICLE) && nearby.passengers().stream()
          .anyMatch((EntityRef rider) -> rider.uuid().equals(player.uuid()))) {
        return nearby;
      }
    }
    return null;
  }

  @ConfigDescription("A jump while riding leaps your mount with Skyrunner's high jump.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks added to the mount's leap at levels 1, 2 and 3.", impact = "Higher values clear taller walls.")
    double[] extraBlocksByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Height of the leap before the level's extra blocks, in blocks.", impact = "Higher values leap higher at every level.")
    double baseBlocks = 1.5D;

    @ConfigDoc(value = "Maximum distance to the creature in your sights.", impact = "Higher values reach farther.")
    double commandRange = 24D;
    @ConfigDoc(value = "Distance to call combat pets at each level.", impact = "Higher values gather a wider pack.")
    double[] packRadius = {12D, 16D, 20D};
    @ConfigDoc(value = "Extra damage share on the first bite.", impact = "Higher values make the first hit stronger.")
    double biteBonus = 1D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
