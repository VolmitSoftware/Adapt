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

package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.ProjectileSnapshot;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;

public class RangedRicochetBolt extends SimpleAdaptation<RangedRicochetBolt.Config> {
  public static final Id ID = Id.adapt("ranged/ricochet_bolt");
  private static final int MAX_RICOCHETS = 12;
  static final double FACE_LIFT = 0.02D;
  private static final ProjectileMemo<Integer> RICOCHET_COUNT = ProjectileMemo.create();
  private static final ProjectileMemo<Integer> RICOCHET_MAX = ProjectileMemo.create();
  private static final ProjectileMemo<Double> BONUS_DAMAGE = ProjectileMemo.create();
  private static final ProjectileMemo<RicochetProfile> RICOCHET_PROFILE = ProjectileMemo.create();

  private final RicochetHandoff handoff = new RicochetHandoff("Ricochet Bolt");

  public RangedRicochetBolt() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("spectral_arrow"));
    setInterval(1400);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("spectral_arrow"))
        .key("challenge_ranged_ricochet_kills_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("spectral_arrow"))
            .key("challenge_ranged_ricochet_kills_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_ranged_ricochet_kills_50", "ranged.ricochet-bolt.ricochet-kills", 50, 500);
    registerMilestone("challenge_ranged_ricochet_kills_500", "ranged.ricochet-bolt.ricochet-kills", 500, 2000);
  }

  public static RicochetImpact impactOf(ProjectileRef projectile) {
    if (projectile == null) {
      return new RicochetImpact(0, 0D);
    }
    return new RicochetImpact(
        RICOCHET_COUNT.getOrDefault(projectile, 0),
        BONUS_DAMAGE.getOrDefault(projectile, 0D)
    );
  }

  /** Credits the registered Ricochet Bolt for a kill made by a projectile that bounced {@code ricochetCount} times. */
  public static void rewardRicochetKill(PlayerRef player, Loc deathLocation, int ricochetCount) {
    Skill<?> ranged = AdaptApi.isRunning() ? AdaptApi.content().skill(Id.adapt("ranged")).orElse(null) : null;
    if (ranged == null || !ranged.isEnabled()) {
      return;
    }
    for (Adaptation<?> adaptation : ranged.getAdaptations()) {
      if (adaptation instanceof RangedRicochetBolt ricochet) {
        ricochet.rewardManualRicochetKill(player, deathLocation, ricochetCount);
        return;
      }
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, RangedPreferences.SHOTS, RangedPreferences.ALL_PROJECTILES);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getMaxRicochets(level), 1);
    statLore(v, Format.pc(getSpeedBonusPerRicochet(level), 0), 2);
    statLore(v, Format.f(getDamageBonusPerRicochet(level), 2), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef projectile = e.projectile();
    if (RangedHeartseeker.isSeekingProjectile(projectile)
        || getMetadataProfile(projectile) != null
        || !(projectile.shooter() instanceof PlayerRef player)
        || !supportsRicochet(projectile)
        || !preference(player, RangedPreferences.SHOTS).accepts(projectile)
        || (!ShotFilter.projectile(getConfig().projectiles, projectile)
            && !preferenceEnabled(player, RangedPreferences.ALL_PROJECTILES))) {
      return;
    }

    RicochetProfile profile = getActiveProfile(player);
    if (profile != null) {
      applyRicochetProfile(projectile, profile);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileHitEvent e) {
    ProjectileRef projectile = e.projectile();
    // A projectile an earlier handler already removed has no bounce left; a copy of it would land twice.
    if (!projectile.isValid() || !(projectile.shooter() instanceof PlayerRef p)) {
      return;
    }

    if (RangedHeartseeker.isSeekingProjectile(projectile)) {
      return;
    }

    RicochetProfile profile = getMetadataProfile(projectile);
    if (profile == null) {
      return;
    }

    BlockRef hitBlock = e.hitBlock();
    // An egg's hatch roll runs on its block hit even when the event is cancelled, so a bounced egg would roll again.
    if (hitBlock == null || !supportsRicochet(projectile) || RangedProjectiles.EGG.equals(projectile.type())) {
      return;
    }

    int ricochetCount = Math.max(0, RICOCHET_COUNT.getOrDefault(projectile, 0));
    int maxRicochets = Math.min(
        MAX_RICOCHETS,
        Math.max(0, RICOCHET_MAX.getOrDefault(projectile, profile.maximumRicochets()))
    );
    if (ricochetCount >= maxRicochets) {
      fx(hitBlock.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, p)
          .burst(Particles.SMOKE, 4, 0.2D)
          .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.3F, 1.2F);
      return;
    }

    Vec3 incoming = resolveIncomingVector(projectile);
    BlockFace hitFace = resolveHitFace(e, incoming);
    if (hitFace == null) {
      return;
    }
    Vec3 faceDirection = direction(hitFace);
    double currentBonusDamage = BONUS_DAMAGE.getOrDefault(projectile, 0D);
    RicochetTransition transition = profile.withMaximumRicochets(maxRicochets)
        .next(ricochetCount, currentBonusDamage, incoming, faceDirection);
    if (transition == null) {
      return;
    }

    Vec3 ricochetDirection = transition.direction();
    if (masterworked(p)) {
      Vec3 bent = bendTowardHostile(p, projectile.location(), faceDirection.normalize());
      if (bent != null) {
        ricochetDirection = bent;
      }
    }
    Vec3 ricochetVelocity = ricochetDirection.multiply(transition.speed());

    Loc bounceLocation = projectile.location()
        .add(faceDirection.normalize().multiply(getConfig().spawnOffsetFromSurface))
        .add(ricochetDirection.multiply(getConfig().spawnOffsetAlongDirection));
    WorldRef bounceWorld = bounceLocation.world();
    int bounceChunkX = bounceLocation.blockX() >> 4;
    int bounceChunkZ = bounceLocation.blockZ() >> 4;
    if (bounceWorld == null || !bounceWorld.isChunkLoaded(bounceChunkX, bounceChunkZ)) {
      return;
    }
    Loc hitCenter = hitBlock.center();
    Bounce bounce = new Bounce(impactPoint(projectile.location(), hitBlock, faceDirection), hitBlock.state(), faceDirection);
    boolean foliaThreading = AdaptApi.scheduler().isRegionized();
    boolean destinationOwned = !foliaThreading
        || AdaptApi.scheduler().owns(bounceLocation);
    RicochetCarriedState carried = RicochetCarriedState.capture(projectile);
    if (!RicochetTransferRules.requiresRegionHandoff(foliaThreading, destinationOwned)) {
      int count = transition.count();
      double bonusDamage = transition.bonusDamage();
      ProjectileRef ricochet = handoff.relaunch(projectile, bounceLocation, ricochetVelocity, p,
          (ProjectileRef target) -> {
            carried.apply(target);
            applyRicochetProfile(target, profile);
            applyRicochetState(target, count, maxRicochets, bonusDamage);
            Trickshot.bounced(this, p, target);
          });
      if (ricochet == null) {
        return;
      }

      emitRicochetFx(p, bounce, transition);
      AdaptApi.scheduler().runEntity(p, () -> rewardRicochetOwned(p, transition));
      e.setCancelled(true);
      projectile.remove();
      return;
    }

    ProjectileSnapshot snapshot = projectile.snapshot();
    if (snapshot == null) {
      return;
    }
    RicochetProjectileTemplate primary = new RicochetProjectileTemplate(
        snapshot,
        bounceLocation,
        ricochetVelocity,
        p,
        profile,
        transition.count(),
        maxRicochets,
        transition.bonusDamage(),
        hitCenter,
        bounce,
        transition,
        carried
    );
    Loc fallbackLocation = resolveTransferFallbackOwned(
        projectile.location(),
        hitBlock,
        incoming
    );
    RicochetProjectileTemplate fallback = fallbackLocation == null
        ? null
        : primary.withSpawnLocation(fallbackLocation);
    RicochetReplacementTicket replacement = handoff.begin(projectile);
    if (replacement == null) {
      return;
    }
    RicochetTransferRequest request = new RicochetTransferRequest(
        primary,
        fallback,
        replacement
    );
    if (!AdaptApi.scheduler().runAt(bounceLocation, () -> completeTransferOwned(request))) {
      handoff.cancel(replacement);
      return;
    }

    e.setCancelled(true);
    projectile.remove();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (RangedHeartseeker.isSeekingProjectile(e.damager())
        || !(e.damager() instanceof ProjectileRef projectile)
        || !(projectile.shooter() instanceof PlayerRef p)
        || !BONUS_DAMAGE.has(projectile)) {
      return;
    }

    if (isProtectedFriendly(p, e.entity())) {
      return;
    }

    double bonusDamage = BONUS_DAMAGE.getOrDefault(projectile, 0D);
    if (bonusDamage > 0 && e.damage() > 0) {
      e.setDamage(e.damage() + bonusDamage);
      int count = Math.min(12, 4 + (int) Math.round(bonusDamage));
      int ricochets = Math.max(1, RICOCHET_COUNT.getOrDefault(projectile, 1));
      fx(e.entity(), FxPriority.COMBAT, FxKind.AESTHETIC, p)
          .burst(Particles.CRIT, count, 0.3D)
          .sound(Sounds.ENTITY_ARROW_HIT, 0.7F, (float) Math.min(2.0, 1.2 + (ricochets * 0.12)));
    }
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDeathEvent e) {
    LastDamage lastDamage = e.entity().lastDamage();
    if (e.platformCancelled()
        || lastDamage == null
        || !(lastDamage.damager() instanceof ProjectileRef projectile)
        || RangedHeartseeker.isSeekingProjectile(projectile)
        || !RICOCHET_COUNT.has(projectile)
        || RICOCHET_COUNT.getOrDefault(projectile, 0) <= 0
        || !(projectile.shooter() instanceof PlayerRef shooter)) {
      return;
    }

    Loc deathLocation = e.entity().location();
    rewardManualRicochetKill(
        shooter,
        deathLocation,
        RICOCHET_COUNT.getOrDefault(projectile, 0)
    );
  }

  /** The direction from {@code from} to the nearest hostile on the open side of the struck face, or null. */
  private Vec3 bendTowardHostile(PlayerRef shooter, Loc from, Vec3 faceNormal) {
    double radius = getConfig().masterworkSeekRadius;
    WorldRef world = from.world();
    if (radius <= 0D || world == null || !AdaptApi.scheduler().ownsArea(from, radius, radius)) {
      return null;
    }
    Vec3 best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef entity : world.entitiesIn(Box.around(from.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef)) {
      if (!(entity instanceof LivingRef living) || living instanceof PlayerRef || living.isDead()
          || !AdaptationDamageTargets.allows(living, true) || isProtectedFriendly(shooter, living)) {
        continue;
      }
      Vec3 toTarget = living.location().add(0D, living.height() * 0.6D, 0D).position().subtract(from.position());
      double distance = toTarget.lengthSquared();
      if (distance <= 0.000001D || distance >= bestDistance || toTarget.dot(faceNormal) <= 0D) {
        continue;
      }
      bestDistance = distance;
      best = toTarget.normalize();
    }
    return best;
  }

  public void rewardManualRicochetKill(
      PlayerRef player,
      Loc deathLocation,
      int ricochetCount
  ) {
    if (player == null || deathLocation == null || ricochetCount <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> rewardRicochetKillOwned(player, deathLocation));
  }

  private void completeTransferOwned(RicochetTransferRequest request) {
    if (!isRuntimeRegistered()) {
      handoff.cancel(request.replacement());
      recoverLostProjectileItem(request.primary());
      return;
    }
    RicochetTransferCompletion primary = completeTransferOwned(
        request.primary(),
        request.replacement()
    );
    if (primary == RicochetTransferCompletion.COMPLETED) {
      return;
    }
    if (primary == RicochetTransferCompletion.REPLACEMENT_REJECTED) {
      return;
    }
    RicochetProjectileTemplate fallback = request.fallback();
    if (fallback == null) {
      handoff.cancel(request.replacement());
      recoverLostProjectileItem(request.primary());
      return;
    }
    boolean scheduled = AdaptApi.scheduler().runAt(fallback.spawnLocation(), () -> {
      RicochetTransferCompletion completion = completeTransferOwned(
          fallback,
          request.replacement()
      );
      if (completion == RicochetTransferCompletion.SPAWN_FAILED) {
        handoff.cancel(request.replacement());
        recoverLostProjectileItem(fallback);
      }
    });
    if (!scheduled) {
      handoff.cancel(request.replacement());
      recoverLostProjectileItem(request.primary());
    }
  }

  private void recoverLostProjectileItem(RicochetProjectileTemplate template) {
    if (!template.snapshot().type().equals(RangedProjectiles.TRIDENT)) {
      return;
    }
    ItemRef item = template.snapshot().item();
    if (item == null || item.isEmpty()) {
      return;
    }

    PlayerRef shooter = template.shooter();
    Loc dropLocation = template.hitCenter();
    boolean handedToShooter = AdaptApi.scheduler().runEntity(shooter, () -> {
      if (shooter.isOnline() && shooter.inventory().addItem(item.copy()).isEmpty()) {
        return;
      }
      dropRecoveredItem(dropLocation, item);
    });
    if (!handedToShooter) {
      dropRecoveredItem(dropLocation, item);
    }
  }

  private void dropRecoveredItem(Loc location, ItemRef item) {
    AdaptApi.scheduler().runAt(location, () -> {
      WorldRef world = location.world();
      if (world != null) {
        world.dropItemNaturally(location.position(), item.copy());
      }
    });
  }

  private RicochetTransferCompletion completeTransferOwned(
      RicochetProjectileTemplate template,
      RicochetReplacementTicket replacement
  ) {
    if (!isRuntimeRegistered()) {
      return RicochetTransferCompletion.SPAWN_FAILED;
    }
    Loc spawnLocation = template.spawnLocation();
    WorldRef world = spawnLocation.world();
    int chunkX = spawnLocation.blockX() >> 4;
    int chunkZ = spawnLocation.blockZ() >> 4;
    if (!world.isChunkLoaded(chunkX, chunkZ)
        || (AdaptApi.scheduler().isRegionized()
        && !AdaptApi.scheduler().owns(world, chunkX, chunkZ))) {
      return RicochetTransferCompletion.SPAWN_FAILED;
    }

    ProjectileRef target;
    try {
      target = template.snapshot().spawn(spawnLocation, template.velocity(), template.shooter(),
          (ProjectileRef created) -> hydrateTemplateOwned(created, template));
      if (target == null) {
        return RicochetTransferCompletion.SPAWN_FAILED;
      }
    } catch (RuntimeException exception) {
      handoff.report("complete region projectile transfer", world, spawnLocation, exception);
      return RicochetTransferCompletion.SPAWN_FAILED;
    }
    if (!handoff.complete(replacement, target)) {
      target.remove();
      return RicochetTransferCompletion.REPLACEMENT_REJECTED;
    }

    Bounce bounce = template.bounce();
    AdaptApi.scheduler().runAt(bounce.impact(), () -> emitRicochetFx(template.shooter(), bounce, template.transition()));
    PlayerRef shooter = template.shooter();
    AdaptApi.scheduler().runEntity(shooter, () -> rewardRicochetOwned(shooter, template.transition()));
    return RicochetTransferCompletion.COMPLETED;
  }

  private void hydrateTemplateOwned(ProjectileRef target, RicochetProjectileTemplate template) {
    template.carried().apply(target);
    applyRicochetProfile(target, template.profile());
    applyRicochetState(target, template.count(), template.maximum(), template.bonusDamage());
    Trickshot.bounced(this, template.shooter(), target);
  }

  private Loc resolveTransferFallbackOwned(Loc impact, BlockRef block, Vec3 incoming) {
    if (block == null || incoming.lengthSquared() <= 0.000001D) {
      return null;
    }
    Vec3 backward = incoming.normalize().multiply(-1D);
    Box occupied = bounds(block).expand(0.05D);
    for (double distance = 0.2D; distance <= 4D; distance += 0.2D) {
      Loc candidate = impact.add(backward.multiply(distance));
      if (!occupied.contains(candidate.position()) && isLoadedOwned(candidate)) {
        return candidate;
      }
    }
    return null;
  }

  private static Box bounds(BlockRef block) {
    List<Box> boxes = block.collisionBoxes();
    if (boxes.isEmpty()) {
      return new Box(block.x(), block.y(), block.z(), block.x(), block.y(), block.z());
    }
    double minX = Double.POSITIVE_INFINITY;
    double minY = Double.POSITIVE_INFINITY;
    double minZ = Double.POSITIVE_INFINITY;
    double maxX = Double.NEGATIVE_INFINITY;
    double maxY = Double.NEGATIVE_INFINITY;
    double maxZ = Double.NEGATIVE_INFINITY;
    for (Box box : boxes) {
      minX = Math.min(minX, box.minX());
      minY = Math.min(minY, box.minY());
      minZ = Math.min(minZ, box.minZ());
      maxX = Math.max(maxX, box.maxX());
      maxY = Math.max(maxY, box.maxY());
      maxZ = Math.max(maxZ, box.maxZ());
    }
    return new Box(minX, minY, minZ, maxX, maxY, maxZ);
  }

  private boolean isLoadedOwned(Loc location) {
    WorldRef world = location.world();
    if (world == null) {
      return false;
    }
    int chunkX = location.blockX() >> 4;
    int chunkZ = location.blockZ() >> 4;
    return world.isChunkLoaded(chunkX, chunkZ)
        && (!AdaptApi.scheduler().isRegionized()
        || AdaptApi.scheduler().owns(world, chunkX, chunkZ));
  }

  private Vec3 resolveIncomingVector(ProjectileRef projectile) {
    Vec3 liveVelocity = projectile.velocity();
    if (liveVelocity.lengthSquared() >= getConfig().minimumLiveVelocitySquared) {
      return liveVelocity;
    }

    Vec3 facing = projectile.location().direction();
    if (facing.lengthSquared() > 0.0000001) {
      return facing.normalize().multiply(Math.max(getConfig().minimumPostBounceSpeed, liveVelocity.length()));
    }

    return liveVelocity;
  }

  private boolean supportsRicochet(ProjectileRef projectile) {
    if (ShotFilter.projectile(getConfig().projectiles, projectile)) {
      return true;
    }

    return getConfig().applyToAllProjectiles
        && (projectile.type().equals(RangedProjectiles.SNOWBALL)
        || projectile.type().equals(RangedProjectiles.EGG));
  }

  private BlockFace resolveHitFace(ProjectileHitEvent e, Vec3 incoming) {
    if (e.hitFace() != null) {
      return e.hitFace();
    }

    double ax = Math.abs(incoming.x());
    double ay = Math.abs(incoming.y());
    double az = Math.abs(incoming.z());

    if (ay >= ax && ay >= az) {
      return incoming.y() > 0 ? BlockFace.DOWN : BlockFace.UP;
    }

    if (ax >= az) {
      return incoming.x() > 0 ? BlockFace.WEST : BlockFace.EAST;
    }

    return incoming.z() > 0 ? BlockFace.NORTH : BlockFace.SOUTH;
  }

  static Vec3 direction(BlockFace face) {
    return new Vec3(face.dx(), face.dy(), face.dz());
  }

  private RicochetProfile getMetadataProfile(ProjectileRef projectile) {
    return RICOCHET_PROFILE.get(projectile);
  }

  RicochetProfile getActiveProfile(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return null;
    }
    return new RicochetProfile(
        getMaxRicochets(level),
        getSpeedBonusPerRicochet(level),
        getDamageBonusPerRicochet(level),
        Math.max(0D, getConfig().minRicochetVelocitySquared),
        Math.max(0D, getConfig().minimumPostBounceSpeed)
    );
  }

  void applyRicochetProfile(ProjectileRef projectile, RicochetProfile profile) {
    RICOCHET_PROFILE.set(projectile, profile);
  }

  void applyRicochetState(ProjectileRef projectile, int count, int maximum, double bonusDamage) {
    RangedProjectiles.markCopy(projectile);
    RICOCHET_COUNT.set(projectile, Math.max(0, count));
    RICOCHET_MAX.set(projectile, Math.max(0, maximum));
    BONUS_DAMAGE.set(projectile, Math.max(0D, bonusDamage));
  }

  /**
   * A bounce seen on the struck face: chips of that block spit off along the reflection with a short streak of the new
   * heading, the block's own hit sound and an arrow hit that rises with each bounce.
   */
  void emitRicochetFx(PlayerRef cause, Bounce bounce, RicochetTransition transition) {
    Vec3 reflected = transition.direction();
    int count = transition.count();
    Id block = bounce.state().type();
    Id hitSound = RicochetSounds.hit(block);
    float arrowPitch = bouncePitch(count);
    Vec3 spit = reflected.multiply(0.3D);
    cue(bounce.impact(), new FxCue(RangedFidelity.CUE_RICOCHET_BOLT_BOUNCE, FxArgs.builder().id("block", block)
            .vector("face", bounce.face()).vector("direction", reflected).integer("count", count).id("sound", hitSound).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, cause, (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(bounce.state()), 6, spit.x(), spit.y(), spit.z(), 0.15D, 0.1D)
            .particle(Particles.CRIT, 2, spit.x(), spit.y(), spit.z(), 0.1D, 0.08D)
            .chord(hitSound, 0.6F, 1.0F, Sounds.ENTITY_ARROW_HIT, 0.5F, arrowPitch));
  }

  static float bouncePitch(int count) {
    return (float) Math.min(2.0D, 1.2D + 0.1D * count);
  }

  /**
   * Where the projectile met the struck face: its position pressed onto the face plane, kept within the face, then
   * lifted {@link #FACE_LIFT} off it so nothing starts inside the block.
   */
  static Loc impactPoint(Loc projectile, BlockRef block, Vec3 face) {
    Loc center = block.center();
    double x = onFace(projectile.x(), center.x(), face.x());
    double y = onFace(projectile.y(), center.y(), face.y());
    double z = onFace(projectile.z(), center.z(), face.z());
    return new Loc(projectile.world(), x + face.x() * FACE_LIFT, y + face.y() * FACE_LIFT, z + face.z() * FACE_LIFT);
  }

  private static double onFace(double at, double center, double normal) {
    if (Math.abs(normal) > 0.5D) {
      return center + 0.5D * Math.signum(normal);
    }
    return Math.max(center - 0.5D, Math.min(center + 0.5D, at));
  }

  /** The struck point, the struck block and the face normal of one bounce, carried across a region handoff. */
  record Bounce(Loc impact, BlockStateRef state, Vec3 face) {
  }

  void rewardRicochetOwned(PlayerRef player, RicochetTransition transition) {
    xp(player, getConfig().xpPerRicochet + (transition.count() * getConfig().xpPerRicochetStep));
    addStat(player, "ranged.ricochet-bolt.total-ricochets", 1);
  }

  private void rewardRicochetKillOwned(PlayerRef player, Loc deathLocation) {
    if (!player.isOnline() || !hasActiveAdaptation(player)) {
      return;
    }
    addStat(player, "ranged.ricochet-bolt.ricochet-kills", 1);
    AdaptApi.scheduler().runAt(deathLocation, () -> GearRigs.stroke(BrushPath.CUT, this, deathLocation.add(0D, 0.1D, 0D), Vec3.UP, 0.3D, 1.1D,
        GearRigs.glass(new Rgb(90, 220, 230)), 9, FxKind.AESTHETIC, player, GearRigs.EVERYONE));
    AdaptApi.scheduler().runAt(deathLocation, () -> fx(deathLocation, FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.FIREWORK, 8, 0.3D)
        .chord(
            Sounds.BLOCK_NOTE_BLOCK_BELL,
            0.6F,
            1.6F,
            Sounds.BLOCK_AMETHYST_BLOCK_CHIME,
            0.5F,
            2.0F
        ));
  }

  /** Bounces a shot of {@code weapon} from {@code player} would make now; 0 when Ricochet Bolt would not take it. */
  int previewBounces(PlayerRef player, Id weapon) {
    int level = getActiveLevel(player);
    return level > 0 && preference(player, RangedPreferences.SHOTS).accepts(weapon) ? getMaxRicochets(level) : 0;
  }

  /** The speed a bolt keeps after each bounce, as a multiple of its speed off the wall. */
  double previewSpeedUp(PlayerRef player) {
    return 1.0D + getSpeedBonusPerRicochet(Math.max(1, getActiveLevel(player)));
  }

  private int getMaxRicochets(int level) {
    return Math.min(
        MAX_RICOCHETS,
        Math.max(1, (int) Math.round(
            getConfig().maxRicochetsBase
                + (getLevelPercent(level) * getConfig().maxRicochetsFactor)
        ))
    );
  }

  private double getSpeedBonusPerRicochet(int level) {
    return Math.min(getConfig().maxSpeedBonusPerRicochet,
        getConfig().speedBonusPerRicochetBase + (getLevelPercent(level) * getConfig().speedBonusPerRicochetFactor));
  }

  private double getDamageBonusPerRicochet(int level) {
    return Math.min(getConfig().maxDamageBonusPerRicochet,
        getConfig().damageBonusPerRicochetBase + (getLevelPercent(level) * getConfig().damageBonusPerRicochetFactor));
  }

  public record RicochetImpact(int count, double bonusDamage) {
    public RicochetImpact {
      count = Math.min(MAX_RICOCHETS, Math.max(0, count));
      bonusDamage = Double.isFinite(bonusDamage) ? Math.max(0D, bonusDamage) : 0D;
    }
  }

  @ConfigDescription("Projectiles ricochet from block impacts with chained bounces, scaling speed, and bonus damage.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Controls Max Ricochets Base for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxRicochetsBase = 1;
    @ConfigDoc(value = "Controls Max Ricochets Factor for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxRicochetsFactor = 3;
    @ConfigDoc(value = "Controls Speed Bonus Per Ricochet Base for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double speedBonusPerRicochetBase = 0.08;
    @ConfigDoc(value = "Controls Speed Bonus Per Ricochet Factor for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double speedBonusPerRicochetFactor = 0.27;
    @ConfigDoc(value = "Controls Max Speed Bonus Per Ricochet for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxSpeedBonusPerRicochet = 0.4;
    @ConfigDoc(value = "Controls Damage Bonus Per Ricochet Base for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageBonusPerRicochetBase = 0.55;
    @ConfigDoc(value = "Controls Damage Bonus Per Ricochet Factor for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageBonusPerRicochetFactor = 2.55;
    @ConfigDoc(value = "Controls Max Damage Bonus Per Ricochet for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxDamageBonusPerRicochet = 3.65;
    @ConfigDoc(value = "Controls Min Ricochet Velocity Squared for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double minRicochetVelocitySquared = 0.09;
    @ConfigDoc(value = "Controls Minimum Live Velocity Squared for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double minimumLiveVelocitySquared = 0.0004;
    @ConfigDoc(value = "Controls Minimum Post Bounce Speed for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double minimumPostBounceSpeed = 0.45;
    @ConfigDoc(value = "Controls Spawn Offset From Surface for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double spawnOffsetFromSurface = 0.22;
    @ConfigDoc(value = "Controls Spawn Offset Along Direction for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double spawnOffsetAlongDirection = 0.14;
    @ConfigDoc(value = "Radius around a bounce searched for a hostile to bend the arrow toward while the skill is masterworked.", impact = "Higher values let bounced arrows find hostiles further from the wall; 0 turns the bend off.")
    double masterworkSeekRadius = 6;
    @ConfigDoc(value = "Controls Spark Particle Count for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int sparkParticleCount = 18;
    @ConfigDoc(value = "Controls Spark Spread for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double sparkSpread = 0.18;
    @ConfigDoc(value = "Controls Crit Particle Count for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int critParticleCount = 10;
    @ConfigDoc(value = "Controls Crit Spread for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double critSpread = 0.14;
    @ConfigDoc(value = "Controls Bounce Pitch Base for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bouncePitchBase = 1.35;
    @ConfigDoc(value = "Controls Bounce Pitch Drop Per Ricochet for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bouncePitchDropPerRicochet = 0.08;
    @ConfigDoc(value = "Controls Spark Pitch Base for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double sparkPitchBase = 1.05;
    @ConfigDoc(value = "Controls Spark Pitch Raise Per Ricochet for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double sparkPitchRaisePerRicochet = 0.07;
    @ConfigDoc(value = "Controls Xp Per Ricochet for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerRicochet = 6;
    @ConfigDoc(value = "Controls Xp Per Ricochet Step for the Ranged Ricochet Bolt adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerRicochetStep = 2;
    @ConfigDoc(value = "Allow ricochet behavior to apply to throwables (snowballs, eggs, pearls, potions, exp bottles) so all supported player projectiles can bounce.", impact = "True enables universal ricochet across most player-thrown projectiles.")
    boolean applyToAllProjectiles = true;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
