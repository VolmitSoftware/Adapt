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

package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;


public class SeaborneSpeed extends SimpleAdaptation<SeaborneSpeed.Config> {
  public static final Id ID = Id.adapt("seaborne/speed");
  private static final double MAX_TRACKED_DISTANCE_PER_MOVE = 4D;
  private static final double STAT_FLUSH_DISTANCE = 4D;
  private static final long ELIGIBILITY_CHECK_INTERVAL_MILLIS = 500L;
  private static final long TRAIL_INTERVAL_MILLIS = 500L;

  private final Map<UUID, SwimSession> swimSessions = playerState();
  private final Cooldowns swimSound = cooldowns();
  private final Cooldowns eligibilityCheck = cooldowns();
  private final Cooldowns swimTrail = cooldowns();
  private Subscription kicked = Subscription.NONE;

  public SeaborneSpeed() {
    super(ID);
    needs(SeaborneSwim.NEED);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.seaborn.dolphin_grace");
    setIcon(Id.minecraft("prismarine_crystals"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("heart_of_the_sea"))
        .key("challenge_seaborne_speed_10k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.VANILLA)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("trident"))
            .key("challenge_seaborne_speed_100k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.VANILLA)
            .build())
        .build());
    registerMilestone("challenge_seaborne_speed_10k", "seaborne.speed.blocks-swum", 10000, 300);
    registerMilestone("challenge_seaborne_speed_100k", "seaborne.speed.blocks-swum", 100000, 1500);
  }

  @Override
  protected void onRuntimeActivated() {
    if (PredictedMotion.available()) {
      kicked = MotionLedger.port().onAct(SeaborneDeclarations.Kernels.DOLPHIN_KICK, this::kicked);
    }
  }

  @Override
  public void unregister() {
    kicked.cancel();
    kicked = Subscription.NONE;
    super.unregister();
  }

  private void kicked(PlayerRef p, MotionResult result) {
    if (result.cue() == null) {
      return;
    }
    withPlayerThread(p, () -> HudStatus.cooldown(p, this, getConfig().kickCooldownTicks * 50L));
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    endSession(player.player());
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GRAY + Text.key("adapt.seaborn.dolphin_grace.speed").withMarkup("level", TextFormat.GREEN + String.valueOf(level) + TextFormat.GRAY).resolve());
    v.addLore(TextFormat.ITALIC + Text.key("adapt.seaborn.dolphin_grace.lore3").resolve());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    if (PredictedMotion.available()) {
      syncKernels(e.player());
    }
    if (!hasPositionChanged(e.from(), e.to())) {
      return;
    }

    PlayerRef player = e.player();
    boolean inWater = player.isInWater();
    if (!inWater && swimSessions.isEmpty()) {
      return;
    }

    UUID playerId = player.uuid();
    boolean activeSession = swimSessions.containsKey(playerId);
    if (!inWater && !activeSession) {
      return;
    }
    if (!activeSession) {
      if (!eligibilityCheck.isReady(playerId, ELIGIBILITY_CHECK_INTERVAL_MILLIS)) {
        return;
      }
      eligibilityCheck.mark(playerId);
    }

    Loc to = e.to();
    double horizontalDistance = trackedHorizontalDistance(
        to.x() - e.from().x(),
        to.z() - e.from().z());
    withPlayerThread(player, e, () -> handleMovement(player, horizontalDistance));
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (!swimSessions.containsKey(player.uuid())) {
      return;
    }
    withPlayerThread(player, e, () -> endSession(player));
  }

  @Handle(priority = EventPriority.LOWEST, ignoreCancelled = false)
  public void on(PlayerQuitEvent e) {
    endSession(e.player());
    PredictedMotion.forget(e.player().uuid());
  }

  private void handleMovement(PlayerRef player, double horizontalDistance) {
    if (!player.isInWater()) {
      endSession(player);
      return;
    }

    UUID playerId = player.uuid();
    SwimSession session = swimSessions.get(playerId);
    boolean started = session == null;
    if (started) {
      int level = resolveEligibleLevel(player);
      if (level <= 0) {
        return;
      }
      session = new SwimSession(level, System.currentTimeMillis() + ELIGIBILITY_CHECK_INTERVAL_MILLIS);
      swimSessions.put(playerId, session);
      applySwimBoost(player, level);
      applySwimGrace(player, level);
    } else if (System.currentTimeMillis() >= session.nextEligibilityCheckAt) {
      int level = resolveEligibleLevel(player);
      if (level <= 0) {
        endSession(player);
        return;
      }
      session.level = level;
      applySwimBoost(player, level);
      applySwimGrace(player, level);
      session.nextEligibilityCheckAt = System.currentTimeMillis() + ELIGIBILITY_CHECK_INTERVAL_MILLIS;
    }

    if (horizontalDistance > 0D) {
      session.pendingDistance += horizontalDistance;
      if (session.pendingDistance >= STAT_FLUSH_DISTANCE) {
        flushDistance(player, session);
      }
    }

    if (started) {
      playEntryEffect(player);
    }
    playTrail(player, playerId);
  }

  private int resolveEligibleLevel(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return 0;
    }
    return SeaborneSwim.wearsDepthStrider(player) ? 0 : level;
  }

  private void applySwimBoost(PlayerRef player, int level) {
    SeaborneSwim.applyBoost(this, player, SeaborneSwim.waterEfficiencyAmount(level, getMaxLevel()));
  }

  private void syncKernels(PlayerRef player) {
    int level = isPlayerEnabled(player) ? resolveEligibleLevel(player) : 0;
    if (level <= 0) {
      PredictedMotion.sync(player, SeaborneDeclarations.Kernels.SWIM, null);
      PredictedMotion.sync(player, SeaborneDeclarations.Kernels.DOLPHIN_KICK, null);
      return;
    }
    double share = (double) level / Math.max(1, getMaxLevel());
    PredictedMotion.sync(player, SeaborneDeclarations.Kernels.SWIM, new MotionTuning(level, Map.of(
        "accel", getConfig().swimAccel * share, "cap", getConfig().swimCapBase + (getConfig().swimCapFactor * share))));
    PredictedMotion.sync(player, SeaborneDeclarations.Kernels.DOLPHIN_KICK, new MotionTuning(level, Map.of(
        "kick", getConfig().kickStrength * (0.5D + (0.5D * share)), "cooldown", (double) getConfig().kickCooldownTicks,
        "cap", getConfig().swimCapBase + (getConfig().swimCapFactor * share) + getConfig().kickStrength)));
  }

  private void applySwimGrace(PlayerRef player, int level) {
    if (PredictedMotion.available()) {
      return;
    }
    SeaborneSwim.applyGrace(player, SeaborneSwim.graceDurationTicks(level, getMaxLevel()));
  }

  private void playEntryEffect(PlayerRef player) {
    FxAttach entry = Fx.attach(this, player, FxCue.of(SeaborneDeclarations.Cues.GRACE_ENTRY), FxKind.AESTHETIC, player);
    if (entry.active()) {
      AdaptApi.scheduler().runEntity(player, entry::end, 10L);
      return;
    }
    timeline(player, FxKind.AESTHETIC, player)
        .duration(10)
        .priority(FxPriority.TRANSITION)
        .cullRadius(24)
        .frame((f, tick, progress) -> {
          f.ring(Particles.BUBBLE, 0.8D - (0.5D * progress), 12, 0.1D);
          f.dustRing(0.8D - (0.5D * progress), 8, 0.9F);
          if (tick == 0) {
            f.chord(Sounds.ENTITY_DOLPHIN_SPLASH, 0.45F, 1.2F, Sounds.BLOCK_CONDUIT_AMBIENT_SHORT, 0.3F, 1.4F);
          }
        })
        .start();
  }

  private void playTrail(PlayerRef player, UUID playerId) {
    if (!swimTrail.isReady(playerId, TRAIL_INTERVAL_MILLIS)) {
      return;
    }
    swimTrail.mark(playerId);

    Vec3 movement = player.movement();
    double speedSquared = movement.lengthSquared();
    if (speedSquared <= 0.09D) {
      return;
    }

    int count = Math.min(6, 3 + (int) (speedSquared * 2D));
    cue(player.location(), new FxCue(SeaborneDeclarations.Cues.GRACE_TRAIL, FxArgs.builder().vector("direction", movement).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .trail(Particles.BUBBLE, -movement.x(), -movement.y(), -movement.z(), 1.4D, count)
            .particle(Particles.GLOW, 1, 0D, 0.4D, 0D, 0.1D, 0D));
    if (swimSound.isReady(playerId, 2000L)) {
      swimSound.mark(playerId);
      fx(player.location(), FxPriority.TRAIL, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_DOLPHIN_SPLASH, 0.25F, 1.1F);
    }
  }

  private void endSession(PlayerRef player) {
    SwimSession session = swimSessions.remove(player.uuid());
    if (session == null) {
      return;
    }
    SeaborneSwim.removeBoost(this, player);
    flushDistance(player, session);
  }

  private void flushDistance(PlayerRef player, SwimSession session) {
    if (session.pendingDistance <= 0D) {
      return;
    }
    addStat(player, "seaborne.speed.blocks-swum", session.pendingDistance);
    session.pendingDistance = 0D;
  }

  private static boolean hasPositionChanged(Loc from, Loc to) {
    return to != null
        && from.sameWorld(to)
        && (from.x() != to.x() || from.y() != to.y() || from.z() != to.z());
  }

  static double trackedHorizontalDistance(double deltaX, double deltaZ) {
    if (!Double.isFinite(deltaX) || !Double.isFinite(deltaZ)) {
      return 0D;
    }
    return Math.min(MAX_TRACKED_DISTANCE_PER_MOVE, Math.sqrt((deltaX * deltaX) + (deltaZ * deltaZ)));
  }

  @ConfigDescription("Swim faster with dolphin-like grace.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Speed added along the look each tick of a predicted sprint-swim at the top level.", impact = "Higher values make swimmers reach top speed sooner.")
    double swimAccel = 0.03;
    @ConfigDoc(value = "Top swim speed of a predicted swimmer at level 0, in blocks per tick.", impact = "Higher values raise every level's top speed.")
    double swimCapBase = 0.35;
    @ConfigDoc(value = "Top swim speed added between level 0 and the top level, in blocks per tick.", impact = "Higher values reward higher levels more.")
    double swimCapFactor = 0.35;
    @ConfigDoc(value = "Speed a predicted dolphin kick adds at the top level, in blocks per tick.", impact = "Higher values make each kick stronger.")
    double kickStrength = 0.6;
    @ConfigDoc(value = "Ticks between two predicted dolphin kicks.", impact = "Lower values allow kicks more often.")
    int kickCooldownTicks = 30;

    public Config() {
      initialCost = 2;
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 7;
    }
  }

  private static final class SwimSession {
    private int level;
    private long nextEligibilityCheckAt;
    private double pendingDistance;

    private SwimSession(int level, long nextEligibilityCheckAt) {
      this.level = level;
      this.nextEligibilityCheckAt = nextEligibilityCheckAt;
    }
  }
}
