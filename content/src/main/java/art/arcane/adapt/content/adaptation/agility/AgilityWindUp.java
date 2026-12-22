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

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.RunsWithoutLearnedAdaptation;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDismountEvent;
import art.arcane.adapt.platform.event.entity.EntityMountEvent;
import art.arcane.adapt.platform.event.entity.EntityToggleGlideEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerGameModeChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleFlightEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class AgilityWindUp extends SimpleAdaptation<AgilityWindUp.Config> {
  public static final Id ID = Id.adapt("agility/wind_up");
  public static final PlayerPreference<CommonPreferences.Scale> SPEED = CommonPreferences.scale("speed", Text.key("adapt.agilitywindup.preferences.preference_speed"));

  private static final double DEFAULT_WALK_SPEED = 0.2D;
  private static final long SPRINT_DROP_GRACE_MILLIS = 150L;
  public final AgilityRunRamp runRamp = new AgilityRunRamp(this, playerState(),
      (PlayerRef player, double ticks) -> addStat(player, "agility.wind-up.max-speed-ticks", ticks));
  /** When a masterworked player last pressed sneak; the run survives the sprint drop for a short window after. */
  private final Cooldowns sneakCarry = cooldowns();
  /** When a masterworked run last lost its sprint; the sneak that caused it may arrive a moment later. */
  private final Cooldowns sprintDrop = cooldowns();
  private final Map<UUID, Long> heldUntil = playerState();

  public AgilityWindUp() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("powered_rail"));
    setInterval(50);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("powered_rail"))
        .key("challenge_agility_wind_up_10min")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_agility_wind_up_10min", "agility.wind-up.max-speed-ticks", 12000, 400);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SPEED);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    clearAndRemoveState(player.player());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getWindupSpeed(getLevelPercent(level)), 0), 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getWindupTicks(getLevelPercent(level)) * 50D, 1), 2);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    clearAndRemoveState(e.player());
    heldUntil.remove(e.player().uuid());
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    clearAndRemoveState(e.player());
    heldUntil.remove(e.player().uuid());
  }

  @ReceiveCancelledEvents
  @Handle
  public void on(EntityMountEvent event) {
    if (!(event.entity() instanceof PlayerRef p)) {
      return;
    }

    clearAndRemoveState(p);
  }

  @ReceiveCancelledEvents
  @Handle
  public void on(EntityDismountEvent event) {
    if (!(event.entity() instanceof PlayerRef p)) {
      return;
    }

    clearAndRemoveState(p);
  }

  private double getWindupTicks(double factor) {
    return (getConfig().windupTicksSlowest + Math.min(1D, factor) * (getConfig().windupTicksFastest - getConfig().windupTicksSlowest));
  }

  private double getWindupSpeed(double factor) {
    return getConfig().windupSpeedBase + (factor * getConfig().windupSpeedLevelMultiplier);
  }

  @Handle
  @RunsWithoutLearnedAdaptation
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    updatePlayer(p, p.isSprinting());
  }

  @Handle
  public void on(PlayerToggleSprintEvent e) {
    if (!e.isSprinting()) {
      PlayerRef p = e.player();
      if (masterworked(p) && runRamp.tracking(p.uuid())) {
        sprintDrop.mark(p.uuid());
        return;
      }
      if (held(p.uuid())) {
        return;
      }
      clearAndRemoveState(p);
      return;
    }
    updatePlayer(e.player(), true);
  }

  @Handle
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking()) {
      return;
    }
    PlayerRef p = e.player();
    if (masterworked(p) && runRamp.tracking(p.uuid())) {
      sneakCarry.mark(p.uuid());
      return;
    }
    clearAndRemoveState(p);
  }

  /** Whether Wind Up's run has ramped to its top for the player. */
  public boolean atTopSpeed(PlayerRef p) {
    AgilityRunRamp.State state = runRamp.states.get(p.uuid());
    double factor = getLevelPercent(getActiveLevel(p));
    return state != null && factor > 0D && state.runningTicks >= Math.max(1D, getWindupTicks(factor));
  }

  /** Keeps the run bonus from resetting when sprint stops until {@code untilMillis}; it never raises it and 0 releases. */
  public void holdRun(UUID player, long untilMillis) {
    if (untilMillis <= 0L) {
      heldUntil.remove(player);
    } else {
      heldUntil.put(player, untilMillis);
    }
  }

  private boolean held(UUID player) {
    Long until = heldUntil.get(player);
    if (until == null) {
      return false;
    }
    if (System.currentTimeMillis() < until) {
      return true;
    }
    heldUntil.remove(player, until);
    return false;
  }

  private boolean carried(PlayerRef p) {
    UUID id = p.uuid();
    return (sneakCarry.remaining(id, getConfig().masterworkSneakCarryMillis) > 0
        || sprintDrop.remaining(id, Math.max(SPRINT_DROP_GRACE_MILLIS, LongStride.hold(this, p))) > 0) && masterworked(p);
  }

  @Handle
  public void on(PlayerToggleFlightEvent e) {
    if (e.isFlying()) {
      clearAndRemoveState(e.player());
    }
  }

  @Handle
  public void on(EntityToggleGlideEvent e) {
    if (e.entity() instanceof PlayerRef p && e.gliding()) {
      clearAndRemoveState(p);
    }
  }

  @Handle
  public void on(PlayerGameModeChangeEvent e) {
    GameMode mode = e.newGameMode();
    if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) {
      clearAndRemoveState(e.player());
    }
  }

  private void updatePlayer(PlayerRef p, boolean sprinting) {
    if (p == null || !p.isOnline()) {
      return;
    }

    if (!sprinting && !runRamp.tracking(p.uuid())) {
      return;
    }
    boolean carried = carried(p);
    if (!sprinting && (carried || held(p.uuid())) && AgilityRunRamp.eligible(p, true)) {
      return;
    }
    if (!sprinting || !AgilityRunRamp.eligible(p, carried) || !hasActiveAdaptation(p)) {
      runRamp.clear(p);
      return;
    }

    double factor = getLevelPercent(getActiveLevel(p));
    if (factor <= 0) {
      runRamp.clear(p);
      return;
    }

    double speedMultiplier = preference(p, SPEED).multiplier();
    double windupSpeed = getWindupSpeed(factor);
    runRamp.update(p, new AgilityRunRamp.Ramp(getWindupTicks(factor), true,
        (double progress) -> targetBonus((progress * windupSpeed), getConfig().walkSpeedBonusScalar,
            getConfig().maxWalkSpeed) * speedMultiplier,
        getConfig().walkSpeedLerpPerTick, getConfig().movementVelocityThreshold), System.currentTimeMillis());
  }

  private void clearAndRemoveState(PlayerRef p) {
    runRamp.clear(p);
  }

  static double targetBonus(double speedIncrease, double bonusScalar, double maxWalkSpeed) {
    double target = Math.max(0D, speedIncrease) * Math.max(0D, bonusScalar);
    double cap = Math.max(0D, (Math.max(0D, maxWalkSpeed) / DEFAULT_WALK_SPEED) - 1D);
    return Math.min(target, cap);
  }


  @ConfigDescription("Get faster the longer you sprint.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Windup Ticks Slowest for the Agility Wind Up adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double windupTicksSlowest = 180;
    @ConfigDoc(value = "Controls Windup Ticks Fastest for the Agility Wind Up adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double windupTicksFastest = 60;
    @ConfigDoc(value = "Controls Windup Speed Base for the Agility Wind Up adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double windupSpeedBase = 0.22;
    @ConfigDoc(value = "Controls Windup Speed Level Multiplier for the Agility Wind Up adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double windupSpeedLevelMultiplier = 0.225;
    @ConfigDoc(value = "Scales the relative movement-speed modifier gained from windup speed increase while sprinting.", impact = "Higher values produce a stronger relative speed bonus.")
    double walkSpeedBonusScalar = 0.75;
    @ConfigDoc(value = "Smooths the relative movement-speed modifier toward the windup target bonus each tick.", impact = "Higher values ramp faster; lower values feel softer.")
    double walkSpeedLerpPerTick = 0.45;
    @ConfigDoc(value = "Effective walk-speed ceiling expressed against the 0.2 vanilla base; the relative movement-speed bonus is capped at maxWalkSpeed / 0.2 - 1.", impact = "Higher values raise the relative bonus cap for faster grounded sprinting.")
    double maxWalkSpeed = 0.35;
    @ConfigDoc(value = "Minimum horizontal movement speed required for max-speed stat credit.", impact = "Higher values require clearer movement before counting max-speed ticks.")
    double movementVelocityThreshold = 0.015;
    @ConfigDoc(value = "Milliseconds a masterworked run keeps its built-up speed after a sneak press drops the sprint.", impact = "Higher values forgive longer sneaks; the speed is lost if the sprint has not resumed by then.")
    long masterworkSneakCarryMillis = 1500L;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }


  static void igniteFx(Adaptation<?> owner, PlayerRef p) {
    Vec3 back = p.movement();
    BlockStateRef floor = p.world().blockAt(p.location()).relative(BlockFace.DOWN).state();
    Vec3 flat = back.withY(0D);
    Vec3 behind = flat.lengthSquared() < 1.0E-6D ? Vec3.ZERO : flat.normalize().multiply(-0.4D);
    Fx.cue(owner, p, new FxCue(AgilityMotionIds.CUE_WIND_IGNITE, FxArgs.builder().vector("direction", back).id("floor", floor.type())
            .build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(floor), 4, behind.x(), 0.05D, behind.z(), 0.15D, 0.05D)
        .particle(Particles.CLOUD, 2, behind.x(), 0.1D, behind.z(), 0.1D, 0.02D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.35F, 1.5F));
  }

  static void chargeFx(Adaptation<?> owner, PlayerRef p, int bracket) {
    Fx.cue(owner, p, new FxCue(AgilityMotionIds.CUE_WIND_UP, FxArgs.builder().integer("bracket", bracket)
        .build()), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p, (FxEmitter fx) -> {
          MotionRigs.gust(owner, p.location(), 1.5D - (bracket * 0.2D), 0.4D, 8, Rgb.of(0xFFFFFF), FxKind.FUNCTIONAL, p);
          fx.sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.4F, 0.6F + (bracket * 0.2F));
        });
  }

  static void winddownFx(Adaptation<?> owner, PlayerRef p) {
    Fx.cue(owner, p.location(), new FxCue(AgilityMotionIds.CUE_WIND_DOWN, FxArgs.builder()
            .vector("direction", p.movement()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .burst(Particles.SMOKE, 3, 0.1D)
        .sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.3F, 0.5F));
  }
}
