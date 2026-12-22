/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.fx.ChronosBind;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.projectile.ProjectileCooperativeKeys;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.RangedHeartseeker;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import art.arcane.adapt.platform.value.Vec3;
import java.util.List;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ChronosTemporalEcho extends SimpleAdaptation<ChronosTemporalEcho.Config> {
  public static final Id ID = Id.adapt("chronos/temporal_echo");
  public static final PlayerPreference<CommonPreferences.Toggle> ARROW = CommonPreferences.toggle("arrow", Text.key("adapt.chronos.preferences.chronostemporalecho.arrow"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> SNOWBALL = CommonPreferences.toggle("snowball", Text.key("adapt.chronos.preferences.chronostemporalecho.snowball"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> EGG = CommonPreferences.toggle("egg", Text.key("adapt.chronos.preferences.chronostemporalecho.egg"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> ENDER_PEARL = CommonPreferences.toggle("ender-pearl", Text.key("adapt.chronos.preferences.chronostemporalecho.ender-pearl"), CommonPreferences.Toggle.ON);

  public static final PlayerPreference<CommonPreferences.Toggle> MELEE = CommonPreferences.toggle("melee",
      Text.key("adapt.chronos.temporal_echo.melee"), CommonPreferences.Toggle.ON);
  private static final Id CLOCK = Id.minecraft("clock");
  private static final int SWING_TICKS = 5;
  private static final int RETURN_TICKS = 40;
  private static final Id ARROW_TYPE = Id.minecraft("arrow");
  private static final Id SNOWBALL_TYPE = Id.minecraft("snowball");
  private static final Id EGG_TYPE = Id.minecraft("egg");
  private static final Id ENDER_PEARL_TYPE = Id.minecraft("ender_pearl");
  private static final Map<UUID, UUID> ECHO_OWNERS = new ConcurrentHashMap<>();
  private static final long ECHO_TRAIL_TICKS = 4L;
  /** Ticks the ghost holds its bow drawn before letting go. */
  private static final int GHOST_DRAW_TICKS = 6;
  private static final double ECHO_PATH_BLOCKS = 2.5D;
  private final Cooldowns cooldowns = cooldowns();

  public ChronosTemporalEcho() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("amethyst_cluster"));
    setInterval(1600);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("spectral_arrow"))
        .key("challenge_chronos_echo_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_chronos_echo_200", "chronos.temporal-echo.echo-hits", 200, 400);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, MELEE, ARROW, SNOWBALL, EGG, ENDER_PEARL);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getEchoDelayTicks(level) * 50D, 1), 1);
    statLore(v, Format.pc(getEchoVelocityFactor(level), 0), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownMillis(level), 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent event) {
    if (event.isCancelled() || event.cause() != DamageCause.ENTITY_ATTACK || event.finalDamage() <= 0) {
      return;
    }
    MeleeContext hit = resolveMeleeContext(event, item -> true);
    if (hit == null || !preferenceEnabled(hit.attacker(), MELEE)) {
      return;
    }
    PlayerRef p = hit.attacker();
    LivingRef target = hit.target();
    long cooldown = getCooldownMillis(hit.level());
    if (!cooldowns.isReady(p.uuid(), cooldown)) {
      return;
    }
    Loc from = p.location();
    ItemRef offhand = p.inventory().offHand();
    if (p.isSneaking() && offhand != null && CLOCK.equals(offhand.type())) {
      Loc mark = target.location();
      if (!canReturn(p, target, mark)) {
        return;
      }
      if (AdaptApi.scheduler().runEntity(target, () -> returnTarget(p, target, mark), RETURN_TICKS)) {
        cooldowns.mark(p.uuid(), Math.max(12000L, cooldown));
        fx(mark, FxPriority.COMBAT, FxKind.FUNCTIONAL, p).particle(Particles.REVERSE_PORTAL, 3, 0, 0.4, 0, 0.15, 0.03);
      }
      return;
    }
    double amount = event.damage() * Math.min(1D, Math.max(0D, getConfig().meleeShare));
    if (!(amount > 0) || !Double.isFinite(amount)) {
      return;
    }
    if (AdaptApi.scheduler().runEntity(target, () -> strike(p, target, from, amount), SWING_TICKS)) {
      cooldowns.mark(p.uuid(), cooldown);
      RewindShadows.swing(this, p, from, hit.mainHand(), SWING_TICKS);
    }
  }

  private boolean stillHostile(PlayerRef p, LivingRef target, Loc origin) {
    return AdaptApi.scheduler().owns(p) && target.isValid() && !target.isDead()
        && resolveDelayedEchoLevel(p) > 0 && preferenceEnabled(p, MELEE)
        && origin.sameWorld(target.location()) && origin.sameWorld(p.location())
        && canDamageTarget(p, target);
  }

  private void strike(PlayerRef p, LivingRef target, Loc from, double amount) {
    if (!stillHostile(p, target, from) || target.location().distanceSquared(from) > 25
        || p.location().distanceSquared(from) > 25 || !p.hasLineOfSight(target)) {
      return;
    }
    double before = target.health() + target.absorption();
    AbilityDamage.deal(target, amount, p);
    if (target.health() + target.absorption() < before) {
      rewardEchoHit(p);
      if (!target.isDead() && !(target instanceof PlayerRef) && masterworked(p)
          && target.effect(ChronosTime.slowEffect()) != null) {
        ChronosRoot.root(target, getConfig().masterworkRootTicks, getConfig().masterworkRootAmplifier);
        ChronosAberrantTouch.rootFx(this, target, ChronosBind.ECHO, p);
      }
    }
  }

  private boolean canReturn(PlayerRef p, LivingRef target, Loc mark) {
    return target.vehicle() == null && target.passengers().isEmpty() && target.width() <= 0.9
        && canInteract(p, mark) && canInteract(p, target.location())
        && (!(target instanceof PlayerRef other) || canInteract(other, mark))
        && RiftBlinkPath.isSafeDestination(mark, target.height());
  }

  private void returnTarget(PlayerRef p, LivingRef target, Loc mark) {
    if (!stillHostile(p, target, mark) || target.location().distanceSquared(mark) > 144
        || p.location().distanceSquared(mark) > 144 || target.location().distanceSquared(mark) < 0.25
        || !canReturn(p, target, mark)) {
      return;
    }
    Loc left = target.location();
    target.teleport(mark, TeleportCause.PLUGIN).thenAccept(ok -> {
      if (Boolean.TRUE.equals(ok)) {
        AdaptApi.scheduler().runEntity(target, () -> {
          if (target.isValid() && target.location().sameWorld(mark)) {
            target.setFallDistance(0);
            target.setVelocity(Vec3.ZERO);
            fx(left, FxPriority.COMBAT, FxKind.FUNCTIONAL, p).particle(Particles.REVERSE_PORTAL, 4, 0, 0.7, 0, 0.2, 0.05);
          }
        });
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef launched = e.projectile();
    if (RangedHeartseeker.isSeekingProjectile(launched)
        || !(launched.shooter() instanceof PlayerRef p)
        || !hasActiveAdaptation(p)
        || isEcho(launched)
        || RangedProjectiles.isCopy(launched)) {
      return;
    }

    EchoType echoType = getEchoType(launched);
    if (echoType == null || !preferenceEnabled(p, switch (echoType) {
      case ARROW -> ARROW;
      case SNOWBALL -> SNOWBALL;
      case EGG -> EGG;
      case ENDER_PEARL -> ENDER_PEARL;
    })) {
      return;
    }

    if (echoType == EchoType.ENDER_PEARL && !ProjectileCooperativeKeys.isUnclaimed(launched.data())) {
      return;
    }

    int level = getActiveLevel(p);
    long cooldownMillis = getCooldownMillis(level);
    if (!cooldowns.isReady(p.uuid(), cooldownMillis)) {
      return;
    }

    cooldowns.mark(p.uuid(), cooldownMillis);
    Vec3 originalVelocity = launched.velocity();
    int delay = getEchoDelayTicks(level);
    AdaptApi.scheduler().runEntity(p, () -> spawnEcho(p, echoType, originalVelocity), delay);
    cue(p.eyeLocation(), new FxCue(ChronosCues.ECHO, flight(originalVelocity)), FxPriority.TRAIL, FxKind.AESTHETIC, p,
        (FxEmitter cueFx) -> cueFx.particle(Particles.ENCHANT, 2, 0, 0, 0, 0.2D, 0.02D));
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void on(ProjectileHitEvent e) {
    ProjectileRef projectile = e.projectile();
    if (!isEcho(projectile)) {
      return;
    }

    // Echo pearls must never teleport the shooter. Cancelling the hit does not stop the
    // vanilla pearl teleport on 26.2; only removing the entity before it resolves does. The cancel keeps
    // later pearl handlers from bouncing or landing it.
    boolean refused = e.isCancelled();
    if (ENDER_PEARL_TYPE.equals(projectile.type())) {
      e.setCancelled(true);
      projectile.remove();
    }

    if (refused || !(e.hitEntity() instanceof LivingRef target)) {
      return;
    }

    UUID ownerId = getEchoOwnerId(projectile);
    if (isProtectedEchoTarget(ownerId, target)) {
      return;
    }

    target.setNoDamageTicks(0);
    target.setLastHurtAmount(0.0D);

    if (projectile.shooter() instanceof PlayerRef shooter) {
      if (!(target instanceof PlayerRef) && masterworked(shooter) && target.effect(ChronosTime.slowEffect()) != null) {
        ChronosRoot.root(target, getConfig().masterworkRootTicks, getConfig().masterworkRootAmplifier);
        ChronosAberrantTouch.rootFx(this, target, ChronosBind.ECHO, shooter);
      }
      AdaptApi.scheduler().runEntity(shooter, () -> rewardEchoHit(shooter));
    }
  }

  private void rewardEchoHit(PlayerRef shooter) {
    if (resolveDelayedEchoLevel(shooter) <= 0) {
      return;
    }
    addStat(shooter, "chronos.temporal-echo.echo-hits", 1);
  }

  private void spawnEcho(PlayerRef p, EchoType type, Vec3 velocity) {
    int activeLevel = resolveDelayedEchoLevel(p);
    if (activeLevel <= 0) {
      return;
    }

    Loc spawnLocation = p.eyeLocation().add(p.location().direction().normalize().multiply(0.35));
    Id entityType = switch (type) {
      case ARROW -> ARROW_TYPE;
      case SNOWBALL -> SNOWBALL_TYPE;
      case EGG -> EGG_TYPE;
      case ENDER_PEARL -> ENDER_PEARL_TYPE;
    };
    if (!(p.world().spawn(entityType, spawnLocation, spawned -> {
    }) instanceof ProjectileRef echo)) {
      return;
    }
    echo.setShooter(p);
    // A player owner makes an arrow collectable; the echo is no arrow to keep.
    echo.setPickupRule(ArrowPickup.DISALLOWED);
    echo.setVelocity(velocity.multiply(getEchoVelocityFactor(activeLevel)));
    pruneEchoOwners();
    ECHO_OWNERS.put(echo.uuid(), p.uuid());

    Loc spawnAt = echo.location();
    if (DecoyPort.current().available()) {
      DecoyPort.current().spawn(p, p.location(), DecoySpec.builder(AdaptIds.EntityStyles.SHADOW_DOUBLE)
          .lifetimeTicks(16).mimicEquipment().hitsToBreak(1).pose(DecoySpec.Pose.STANDING).build())
          .ifPresent((Decoy ghost) -> replayPose(ghost, type));
    }
    cue(spawnAt, new FxCue(ChronosCues.ECHO, flight(velocity)), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter cueFx) -> {
          cueFx.chord(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.75F, 1.35F, Sounds.BLOCK_AMETHYST_BLOCK_HIT, 0.4F, 1.1F);
          ChronosCues.marksRig(this, spawnAt, FxKind.AESTHETIC, p, 0.3D, 0.7D);
        });
    FxAttach trail = Fx.attach(this, echo, FxCue.of(ChronosCues.ECHO_TRAIL), FxKind.AESTHETIC, p);
    if (trail.active()) {
      if (!AdaptApi.scheduler().runEntity(echo, trail::end, ECHO_TRAIL_TICKS, trail::end)) {
        trail.end();
      }
    } else {
      timeline(echo, FxKind.AESTHETIC, p)
          .duration(4)
          .priority(FxPriority.TRAIL)
          .cullRadius(32)
          .frame((f, tick, progress) -> f.particle(Particles.REVERSE_PORTAL, 2, 0, 0, 0, 0.05D, 0.01D))
          .start();
    }

    xp(p, getConfig().xpPerEcho);
  }

  /**
   * Temporal Echo's after-image of {@code player} standing at {@code at} for {@code ticks}, wearing their gear; null
   * where no client draws decoys.
   */
  public static @Nullable EntityRef shade(PlayerRef player, Loc at, int ticks) {
    if (!DecoyPort.current().available() || ticks <= 0) {
      return null;
    }
    return DecoyPort.current().spawn(player, at, DecoySpec.builder(AdaptIds.EntityStyles.SHADOW_DOUBLE)
            .lifetimeTicks(ticks).mimicEquipment().hitsToBreak(1).pose(DecoySpec.Pose.STANDING).build())
        .map(Decoy::entity).orElse(null);
  }

  int resolveDelayedEchoLevel(PlayerRef player) {
    if (!player.isOnline() || player.isDead()) {
      return 0;
    }
    return Math.max(0, getActiveLevel(player));
  }

  /** The ghost repeats the launch: a short bow draw and release for an arrow, a throwing swing for the rest. */
  private static void replayPose(Decoy ghost, EchoType type) {
    if (type == EchoType.ARROW) {
      ghost.useItem(Hand.MAIN_HAND, GHOST_DRAW_TICKS);
      return;
    }
    ghost.swing(Hand.MAIN_HAND);
  }

  /** Where a shot launched at {@code velocity} is headed, a few blocks out, as the path an echo cue draws. */
  private static FxArgs flight(Vec3 velocity) {
    if (velocity == null || velocity.lengthSquared() < 1.0E-6D) {
      return FxArgs.EMPTY;
    }
    Vec3 out = velocity.normalize().multiply(ECHO_PATH_BLOCKS);
    return ChronosCues.offset(out.x(), out.y(), out.z());
  }

  private static boolean isEcho(EntityRef projectile) {
    return ECHO_OWNERS.containsKey(projectile.uuid());
  }

  private static UUID getEchoOwnerId(EntityRef projectile) {
    return ECHO_OWNERS.get(projectile.uuid());
  }

  private static void pruneEchoOwners() {
    ECHO_OWNERS.keySet().removeIf(id -> {
      EntityRef entity = AdaptApi.platform().host().entity(id);
      return entity == null || !entity.isValid();
    });
  }

  private boolean isProtectedEchoTarget(UUID ownerId, LivingRef target) {
    if (isProtectedFriendly(null, target)) {
      return true;
    }
    if (ownerId == null || !target.has(EntityTrait.TAMEABLE)) {
      return false;
    }
    UUID tamer = target.tameOwner();
    return tamer != null && ownerId.equals(tamer);
  }

  private EchoType getEchoType(ProjectileRef projectile) {
    Id type = projectile.type();
    if (ARROW_TYPE.equals(type)) {
      return EchoType.ARROW;
    }

    if (SNOWBALL_TYPE.equals(type)) {
      return EchoType.SNOWBALL;
    }

    if (EGG_TYPE.equals(type)) {
      return EchoType.EGG;
    }

    if (ENDER_PEARL_TYPE.equals(type)) {
      return EchoType.ENDER_PEARL;
    }

    return null;
  }

  private int getEchoDelayTicks(int level) {
    return Math.max(1, (int) Math.round(getConfig().echoDelayTicksBase - (getLevelPercent(level) * getConfig().echoDelayTicksFactor)));
  }

  private double getEchoVelocityFactor(int level) {
    return Math.min(getConfig().maxEchoVelocityFactor, getConfig().echoVelocityFactorBase + (getLevelPercent(level) * getConfig().echoVelocityFactorFactor));
  }

  private long getCooldownMillis(int level) {
    return Math.max(500L, (long) Math.round(getConfig().cooldownMillisBase - (getLevelPercent(level) * getConfig().cooldownMillisFactor)));
  }


  private enum EchoType {
    ARROW,
    SNOWBALL,
    EGG,
    ENDER_PEARL
  }

  @ConfigDescription("A shade repeats a melee hit or projectile. Sneak-hit with an offhand clock to pull the target back after two seconds.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Masterworked: ticks an echo roots a creature already under slowed time.", impact = "Higher values hold it in place longer.")
    int masterworkRootTicks = 20;
    @ConfigDoc(value = "Masterworked: Slowness amplifier of that root where ticks do not scale.", impact = "Higher values slow it harder; 10 or more stops it.")
    int masterworkRootAmplifier = 10;
    @ConfigDoc(value = "Controls Echo Delay Ticks Base for the Chronos Temporal Echo adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double echoDelayTicksBase = 18;
    @ConfigDoc(value = "Controls Echo Delay Ticks Factor for the Chronos Temporal Echo adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double echoDelayTicksFactor = 10;
    @ConfigDoc(value = "Controls Echo Velocity Factor Base for the Chronos Temporal Echo adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double echoVelocityFactorBase = 0.45;
    @ConfigDoc(value = "Controls Echo Velocity Factor Factor for the Chronos Temporal Echo adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double echoVelocityFactorFactor = 0.45;
    @ConfigDoc(value = "Controls Max Echo Velocity Factor for the Chronos Temporal Echo adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxEchoVelocityFactor = 0.92;
    @ConfigDoc(value = "Controls Cooldown Millis Base for the Chronos Temporal Echo adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownMillisBase = 5000;
    @ConfigDoc(value = "Fraction of the original melee damage repeated by a shade.", impact = "0 disables shade strikes, 1 repeats the full hit.")
    double meleeShare = 0.45;
    @ConfigDoc(value = "Controls Cooldown Millis Factor for the Chronos Temporal Echo adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownMillisFactor = 2600;
    @ConfigDoc(value = "Controls Xp Per Echo for the Chronos Temporal Echo adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerEcho = 12;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
