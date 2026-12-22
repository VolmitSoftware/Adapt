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

package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

public class AgilityKipUp extends SimpleAdaptation<AgilityKipUp.Config> {
  public static final Id ID = Id.adapt("agility/kip_up");
  public static final PlayerPreference<CommonPreferences.Toggle> SPEED_BURST = CommonPreferences.toggle("speed-burst", Text.key("adapt.agilitykipup.preferences.preference_speed_burst"), CommonPreferences.Toggle.ON);

  private final Cooldowns knockbackAt = cooldowns();
  private final Cooldowns kipCooldown = cooldowns();
  private final Map<UUID, Boolean> wasOnGround = playerState();
  private final Map<UUID, UUID> attackers = playerState();
  private static final List<BiConsumer<PlayerRef, LivingRef>> KIP_WATCHERS = new CopyOnWriteArrayList<>();
  private final MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_KIP_UP);

  public AgilityKipUp() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("shield"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shield"))
        .key("challenge_agility_kip_up_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_scrap"))
            .key("challenge_agility_kip_up_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_agility_kip_up_100", "agility.kip-up.recoveries", 100, 300);
    registerMilestone("challenge_agility_kip_up_1k", "agility.kip-up.recoveries", 1000, 1200);
    kernel.onAct(ID, this::kipped);
    pulseOwners(() -> 1000L, kernel::hasGrants, (UUID id) -> MotionGrant.live(), this::grantKernel);
  }

  @Override
  public void unregister() {
    super.unregister();
    kernel.clear(ID);
  }

  private void grantKernel(PlayerRef p) {
    kernel.sync(p, ID, new MotionTuning(getActiveLevel(p), Map.of(
        "push", getConfig().recoverySpeed,
        "cooldown", (double) Math.max(1L, AgilityRecharge.scale(this, p, SkillAgility.flowCooldown(this, p, getConfig().cooldownMillis)) / 50L))));
  }

  private void armKernel(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level <= 0 || !kernel.granted(p.uuid())) {
      return;
    }
    long window = getRecoveryWindowMillis(level);
    kernel.charge(p, 1, kernel.state(p).cooldownTicks());
    AdaptApi.scheduler().runEntity(p, () -> {
      if (knockbackAt.remaining(p.uuid(), window) <= 0) {
        kernel.charge(p, 0, kernel.state(p).cooldownTicks());
      }
    }, Math.max(1L, window / 50L) + 1L);
  }

  private void kipped(PlayerRef p, MotionResult result) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    long cooldownMillis = AgilityRecharge.scale(this, p, SkillAgility.flowCooldown(this, p, Math.max(0L, getConfig().cooldownMillis)));
    if (!kipCooldown.isReady(p.uuid(), cooldownMillis)) {
      return;
    }
    kipCooldown.mark(p.uuid(), cooldownMillis);
    knockbackAt.clear(p.uuid());
    HudStatus.cooldown(p, this, cooldownMillis);
    int speedDurationTicks = getSpeedDurationTicks();
    if (speedDurationTicks > 0 && preferenceEnabled(p, SPEED_BURST)) {
      AgilityKip.speedBurst(this, p, getSpeedAmplifier(level), speedDurationTicks);
    }
    addStat(p, "agility.kip-up.recoveries", 1);
    SkillAgility.flow(this, p, "kip-up");
    xp(p, getConfig().xpPerRecovery);
    launched(p);
  }

  /** Called as Kip-Up launches the player out of a hit, with the living attacker when there was one. */
  public static void onKipUp(BiConsumer<PlayerRef, @Nullable LivingRef> listener) {
    KIP_WATCHERS.add(listener);
  }

  private void launched(PlayerRef p) {
    launched(p, attackers.remove(p.uuid()));
  }

  /** Includes recovery jumps made by the fused upgrade. */
  public static void launched(PlayerRef p, @Nullable UUID attackerId) {
    if (KIP_WATCHERS.isEmpty()) {
      return;
    }
    EntityRef attacker = attackerId == null ? null : AdaptApi.platform().host().entity(attackerId);
    LivingRef living = attacker instanceof LivingRef hitter && hitter.isValid() ? hitter : null;
    for (BiConsumer<PlayerRef, LivingRef> watcher : KIP_WATCHERS) {
      watcher.accept(p, living);
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SPEED_BURST);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    AgilityKip.clearSpeedBurst(this, player.player());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getRecoveryWindowMillis(level), 1), 1);
    statLore(v, TextFormat.YELLOW, "* ", getSpeedAmplifier(level) + 1, 2);
  }

  void finishCooldown(PlayerRef p) {
    kipCooldown.clear(p.uuid());
  }

  /** Opens the recovery window for a masterworked player whose Cat Reflexes just dodged a shot. */
  void dodged(PlayerRef p) {
    if (!masterworked(p) || !hasActiveAdaptation(p)) {
      return;
    }
    knockbackAt.mark(p.uuid());
    if (MotionGrant.live()) {
      armKernel(p);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || e.damage() <= 0) {
      return;
    }

    if (hasActiveAdaptation(p)) {
      EntityRef hitter = e.damager() instanceof ProjectileRef projectile ? projectile.shooter() : e.damager();
      if (hitter instanceof LivingRef) {
        attackers.put(p.uuid(), hitter.uuid());
      } else {
        attackers.remove(p.uuid());
      }
      knockbackAt.mark(p.uuid());
      if (MotionGrant.live()) {
        armKernel(p);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (MotionGrant.live()) {
      return;
    }
    PlayerRef p = e.player();
    UUID id = p.uuid();
    boolean groundNow = p.isOnGround();
    Boolean previousGround = wasOnGround.put(id, groundNow);
    boolean groundBefore = previousGround == null ? groundNow : previousGround;

    if (!groundBefore || groundNow) {
      return;
    }

    if (p.velocity().y() <= getConfig().jumpVelocityThreshold) {
      return;
    }

    withPlayerThread(p, e, () -> attemptKip(p, e));
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    wasOnGround.remove(id);
    knockbackAt.clear(id);
    attackers.remove(id);
  }

  private void attemptKip(PlayerRef p, PlayerMoveEvent e) {
    if (!AgilityKip.eligible(p)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    UUID id = p.uuid();
    if (knockbackAt.remaining(id, getRecoveryWindowMillis(level)) <= 0) {
      return;
    }

    long cooldownMillis = AgilityRecharge.scale(this, p, SkillAgility.flowCooldown(this, p, Math.max(0L, getConfig().cooldownMillis)));
    if (!kipCooldown.isReady(id, cooldownMillis)) {
      return;
    }

    Vec3 direction = AgilityKip.intendedDirection(p, e);
    if (direction == null) {
      return;
    }

    kipCooldown.mark(id, cooldownMillis);
    knockbackAt.clear(id);

    int speedDurationTicks = getSpeedDurationTicks();
    if (speedDurationTicks > 0 && preferenceEnabled(p, SPEED_BURST)) {
      AgilityKip.speedBurst(this, p, getSpeedAmplifier(level), speedDurationTicks);
    }
    AgilityKip.push(this, p, direction, getConfig().recoverySpeed);

    addStat(p, "agility.kip-up.recoveries", 1);
    SkillAgility.flow(this, p, "kip-up");
    xp(p, getConfig().xpPerRecovery);
    launched(p);
  }

  private long getRecoveryWindowMillis(int level) {
    return Math.max(120L, Math.round(getConfig().recoveryWindowMillisBase
        + (getLevelPercent(level) * getConfig().recoveryWindowMillisFactor)));
  }

  private int getSpeedAmplifier(int level) {
    return speedAmplifier(getLevelPercent(level), getConfig().speedAmplifierBase, getConfig().speedAmplifierFactor);
  }

  private int getSpeedDurationTicks() {
    return speedDurationTicks(getConfig().speedDurationTicks);
  }

  static int speedAmplifier(double levelPercent, double amplifierBase, double amplifierFactor) {
    return Math.max(0, (int) Math.round(amplifierBase + (levelPercent * amplifierFactor)));
  }

  static int speedDurationTicks(int configuredTicks) {
    return Math.max(10, configuredTicks);
  }

  @ConfigDescription("Jump right after taking a hit to convert knockback into recovered momentum and a speed burst.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base recovery window in milliseconds after a hit before level scaling.", impact = "Higher values give more time to kip-up after taking knockback.")
    double recoveryWindowMillisBase = 350;
    @ConfigDoc(value = "Additional recovery window in milliseconds granted at max level.", impact = "Higher values widen the timing window from leveling.")
    double recoveryWindowMillisFactor = 550;
    @ConfigDoc(value = "Base speed-effect amplifier granted on a recovery before level scaling.", impact = "Higher values start the recovery speed burst stronger.")
    double speedAmplifierBase = 0;
    @ConfigDoc(value = "Additional speed-effect amplifier granted at max level.", impact = "Higher values widen the speed-burst gain from leveling.")
    double speedAmplifierFactor = 1.6;
    @ConfigDoc(value = "Duration in ticks of the recovery speed burst.", impact = "Higher values keep the post-recovery speed longer.")
    int speedDurationTicks = 40;
    @ConfigDoc(value = "Horizontal velocity applied toward the intended direction on recovery.", impact = "Higher values fling the player harder out of the knockback.")
    double recoverySpeed = 0.5;
    @ConfigDoc(value = "Minimum upward velocity treated as a jump for triggering a kip-up.", impact = "Higher values require a stronger jump; lower values are more sensitive.")
    double jumpVelocityThreshold = 0.2;
    @ConfigDoc(value = "Cooldown between kip-up recoveries in milliseconds.", impact = "Higher values prevent chaining recoveries too quickly.")
    long cooldownMillis = 3000;
    @ConfigDoc(value = "Experience granted per successful recovery.", impact = "Higher values reward clutch recoveries with more skill xp.")
    double xpPerRecovery = 5;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 4;
      initialCost = 1;
    }
  }


  static void recoveryFx(Adaptation<?> owner, PlayerRef p, Vec3 direction) {
    Loc at = p.location();
    Fx.cue(owner, at, new FxCue(AgilityMotionIds.CUE_KIP_UP, FxArgs.builder().vector("direction", direction).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          MotionRigs.gust(owner, at, 0.3D, 1.4D, 8, Rgb.of(0xE0D4BC), FxKind.AESTHETIC, p);
          fx.chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.6F, 1.3F, Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.6F, 1.0F);
        });
  }
}
