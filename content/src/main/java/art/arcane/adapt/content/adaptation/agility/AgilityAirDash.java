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
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.input.BindingRoute;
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
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToDoubleFunction;

public class AgilityAirDash extends SimpleAdaptation<AgilityAirDash.Config> {
  public static final Id ID = Id.adapt("agility/air_dash");
  public static final String HUNGRY = "adapt.agility.air_dash.hungry";
  public static final PlayerPreference<Trigger> TRIGGER = PlayerPreference.of("trigger", Trigger.class, Trigger.ANY, List.of(
          new PlayerPreference.Choice<>(Trigger.ANY, Text.key("adapt.agilityairdash.preferences.preference_trigger_any"), Id.minecraft("feather"), 1),
          new PlayerPreference.Choice<>(Trigger.SNEAK, Text.key("adapt.agilityairdash.preferences.preference_trigger_sneak"), Id.minecraft("leather_boots"), 1),
          new PlayerPreference.Choice<>(Trigger.EMPTY_HAND, Text.key("adapt.agilityairdash.preferences.preference_trigger_empty_hand"), Id.minecraft("white_stained_glass_pane"), 1))).labelled(Text.key("adapt.agilityairdash.preferences.preference_trigger"));
  public static final PlayerPreference<CommonPreferences.Scale> SPEED = CommonPreferences.scale("speed", Text.key("adapt.agilityairdash.preferences.preference_speed"));

  private final Cooldowns debounce = cooldowns();
  private final Map<UUID, Boolean> sprintJumpActive = playerState();
  private final Map<UUID, Boolean> wasOnGround = playerState();
  public final Map<UUID, Integer> chargesUsed = playerState();
  private final Map<UUID, Integer> banked = playerState();
  private static final Map<Id, ToDoubleFunction<PlayerRef>> SPEED_FACTORS = new ConcurrentHashMap<>();
  private final MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_AIR_DASH);

  public AgilityAirDash() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("phantom_membrane"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("phantom_membrane"))
        .key("challenge_agility_air_dash_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("elytra"))
            .key("challenge_agility_air_dash_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_agility_air_dash_500", "agility.air-dash.dashes", 500, 400);
    registerMilestone("challenge_agility_air_dash_5k", "agility.air-dash.dashes", 5000, 1500);
    kernel.onAct(ID, this::dashed);
    pulseOwners(() -> 1000L, kernel::hasGrants, (UUID id) -> MotionGrant.live(), this::grantKernel);
  }

  @Override
  public void unregister() {
    super.unregister();
    kernel.clear(ID);
  }

  /**
   * Lets a pair ability lengthen the predicted dash of the players it applies to, such as while a slow fall holds;
   * every factor above zero multiplies the dash speed. Call {@link #regrant} when a factor changes.
   */
  public static void contributeSpeed(Id source, ToDoubleFunction<PlayerRef> factor) {
    SPEED_FACTORS.put(source, factor);
  }

  /** Sends the player's predicted dash tuning again now, when it changed. */
  public void regrant(PlayerRef p) {
    if (kernel.granted(p.uuid())) {
      grantKernel(p);
    }
  }

  /** Gives back one spent predicted dash charge; false when the kernel is not granted or no charge is spent. */
  public boolean rearmKernel(PlayerRef p) {
    if (!kernel.granted(p.uuid())) {
      return false;
    }
    int max = MomentumLine.charges(this, p, kernel.level(p.uuid()));
    int charges = kernel.state(p).charges();
    if (charges >= max) {
      return false;
    }
    kernel.charge(p, charges + 1, 0);
    HudStatus.charges(p.uuid(), this, charges + 1, max);
    return true;
  }

  /** Gives back one spent dash charge, predicted or not; Wall Jump calls it on a masterworked kick. */
  public void refundCharge(PlayerRef p) {
    if (MotionGrant.live()) {
      rearmKernel(p);
      return;
    }
    UUID id = p.uuid();
    Integer used = chargesUsed.get(id);
    int level = getActiveLevel(p);
    if (used == null || used <= 0 || level <= 0) {
      return;
    }
    int max = MomentumLine.charges(this, p, level);
    chargesUsed.put(id, used - 1);
    HudStatus.charges(id, this, Math.max(0, max - used + 1), max);
  }

  /** Holds {@code count} extra dashes for the player's next take-off; Momentum Line calls it on a slide. */
  void bank(PlayerRef p, int count) {
    if (count <= 0 || getActiveLevel(p) <= 0) {
      return;
    }
    banked.put(p.uuid(), count);
    if (MotionGrant.live()) {
      refillKernel(p);
    }
  }

  private static double speedFactor(PlayerRef p) {
    double factor = 1D;
    for (ToDoubleFunction<PlayerRef> contribution : SPEED_FACTORS.values()) {
      double value = contribution.applyAsDouble(p);
      if (Double.isFinite(value) && value > 0D) {
        factor *= value;
      }
    }
    return factor;
  }

  private void grantKernel(PlayerRef p) {
    int level = getActiveLevel(p);
    kernel.sync(p, ID, new MotionTuning(level, Map.of(
        "speed", getDashForce(level) * preference(p, SPEED).multiplier() * speedFactor(p),
        "lift", getConfig().upwardLift,
        "cooldown", (double) Math.max(1L, getConfig().debounceMillis / 50L))));
    refillKernel(p);
  }

  private void refillKernel(PlayerRef p) {
    if (!p.isOnGround() || !kernel.granted(p.uuid())) {
      return;
    }
    int max = p.foodLevel() > 0 || masterworked(p) ? MomentumLine.charges(this, p, kernel.level(p.uuid())) + banked.getOrDefault(p.uuid(), 0) : 0;
    if (kernel.state(p).charges() != max) {
      kernel.charge(p, max, 0);
      HudStatus.clear(p.uuid(), this, HudGlyph.CHARGES);
    }
  }

  private void dashed(PlayerRef p, MotionResult result) {
    if (result.chargeSpend() <= 0) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    int max = MomentumLine.charges(this, p, level);
    HudStatus.charges(p.uuid(), this, Math.max(0, result.state().charges() - result.chargeSpend()), max);
    if (!masterworked(p)) {
      AgilityStamina.spend(p, getConfig().hungerCost);
    }
    addStat(p, "agility.air-dash.dashes", 1);
    SkillAgility.flow(this, p, "air-dash");
    xp(p, getConfig().xpPerDash);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return BindingRoute.preferences(List.of(CommonPreferences.ENABLED, TRIGGER, SPEED), TRIGGER);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getDashForce(level) * 20D, 1), 1);
    statLore(v, getMaxCharges(level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (MotionGrant.live()) {
      refillKernel(p);
      if (!p.isOnGround() && !banked.isEmpty()) {
        banked.remove(p.uuid());
      }
      return;
    }
    UUID id = p.uuid();
    boolean groundNow = p.isOnGround();
    Boolean previousGround = wasOnGround.put(id, groundNow);
    boolean groundBefore = previousGround == null ? groundNow : previousGround;

    if (groundNow) {
      if (!sprintJumpActive.isEmpty()) {
        sprintJumpActive.remove(id);
      }
      if (!chargesUsed.isEmpty() && chargesUsed.remove(id) != null) {
        HudStatus.clear(id, this, HudGlyph.CHARGES);
      }
      return;
    }

    if (groundBefore && (p.isSprinting() || masterworked(p))) {
      sprintJumpActive.put(id, true);
      Integer bank = banked.remove(id);
      chargesUsed.put(id, bank == null ? 0 : -bank);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.LEFT_CLICK_AIR) {
      return;
    }

    PlayerRef p = e.player();
    if (MotionGrant.live()) {
      withAdaptedPlayer(p, () -> refuseKernelDash(p));
      return;
    }
    withAdaptedPlayer(p, () -> attemptDash(p));
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    sprintJumpActive.remove(id);
    wasOnGround.remove(id);
    chargesUsed.remove(id);
    banked.remove(id);
  }

  private boolean triggered(PlayerRef p) {
    return AgilityDash.eligible(p) && (preference(p, TRIGGER) != Trigger.SNEAK || p.isSneaking())
        && (preference(p, TRIGGER) != Trigger.EMPTY_HAND || p.inventory().mainHand().isEmpty());
  }

  private void refuseKernelDash(PlayerRef p) {
    if (kernel.granted(p.uuid()) && !p.isOnGround() && p.isSprinting() && p.foodLevel() <= 0 && !masterworked(p)
        && getActiveLevel(p) > 0 && triggered(p)) {
      refuseHungry(this, p);
    }
  }

  /** Tells the player a dash was refused for lack of food. */
  public static void refuseHungry(Adaptation<?> source, PlayerRef p) {
    HudStatus.show(p, source, Text.key(HUNGRY));
  }

  private void attemptDash(PlayerRef p) {
    if (!triggered(p)) {
      return;
    }

    UUID id = p.uuid();
    if (!sprintJumpActive.getOrDefault(id, false)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    int maxCharges = MomentumLine.charges(this, p, level);
    if (chargesUsed.getOrDefault(id, 0) >= maxCharges) {
      return;
    }

    if (!debounce.isReady(id, Math.max(0L, getConfig().debounceMillis))) {
      return;
    }

    boolean masterworked = masterworked(p);
    if (p.foodLevel() <= 0 && !masterworked) {
      refuseHungry(this, p);
      return;
    }

    Vec3 direction = AgilityDash.direction(p);
    if (direction == null) {
      return;
    }

    debounce.mark(id);
    int used = chargesUsed.merge(id, 1, Integer::sum);
    HudStatus.charges(id, this, Math.max(0, maxCharges - used), maxCharges);
    if (!masterworked) {
      AgilityStamina.spend(p, getConfig().hungerCost);
    }

    AgilityDash.launch(this, p, direction, getDashForce(level) * preference(p, SPEED).multiplier(), getConfig().upwardLift);

    addStat(p, "agility.air-dash.dashes", 1);
    SkillAgility.flow(this, p, "air-dash");
    xp(p, getConfig().xpPerDash);
  }

  private double getDashForce(int level) {
    return getConfig().dashForceBase + (getLevelPercent(level) * getConfig().dashForceFactor);
  }

  public int getMaxCharges(int level) {
    return level >= getMaxLevel() ? Math.max(2, getConfig().maxLevelCharges) : 1;
  }

  /** Dash charges the Momentum Line Mastery holds at any level. */
  public int getMomentumLineCharges() {
    return getConfig().momentumLineCharges;
  }

  /** Dashes a slide gives back for the next take-off under the Momentum Line Mastery. */
  public int getMomentumLineRefund() {
    return getConfig().momentumLineRefund;
  }

  @ConfigDescription("Left-click air after a sprint-jump to dash forward with pure horizontal velocity.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base dash velocity in blocks per tick before level scaling.", impact = "Higher values throw the dash further; lower values keep it tame.")
    double dashForceBase = 0.85;
    @ConfigDoc(value = "Additional dash velocity in blocks per tick granted at max level.", impact = "Higher values widen the dash-force gain from leveling.")
    double dashForceFactor = 0.6;
    @ConfigDoc(value = "Small upward velocity added on dash to preserve airtime.", impact = "Higher values keep the dash airborne longer; lower values stay flatter.")
    double upwardLift = 0.12;
    @ConfigDoc(value = "Number of dash charges available at max level per sprint-jump.", impact = "Higher values allow more mid-air dashes before landing at max level.")
    int maxLevelCharges = 2;
    @ConfigDoc(value = "Minimum milliseconds between dash inputs to debounce double clicks.", impact = "Higher values ignore rapid repeat clicks; lower values react faster.")
    long debounceMillis = 250;
    @ConfigDoc(value = "Saturation/hunger cost paid per dash.", impact = "Higher values make dashing drain stamina faster.")
    double hungerCost = 2;
    @ConfigDoc(value = "Experience granted per successful dash.", impact = "Higher values reward dashing with more skill xp.")
    double xpPerDash = 3;
    @ConfigDoc(value = "Momentum Line Mastery: dash charges held at any level.", impact = "Higher values allow more mid-air dashes before landing.")
    int momentumLineCharges = 2;
    @ConfigDoc(value = "Momentum Line Mastery: dashes a Slipstream Slide gives back for the next take-off.", impact = "Higher values give more extra dashes per slide.")
    int momentumLineRefund = 1;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 4;
      initialCost = 2;
    }
  }

  public enum Trigger { ANY, SNEAK, EMPTY_HAND }


  static void dashFx(Adaptation<?> owner, PlayerRef p, Vec3 direction) {
    Loc at = p.location();
    Fx.cue(owner, p, new FxCue(AgilityMotionIds.CUE_DASH, FxArgs.builder().vector("direction", direction).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          MotionRigs.afterimage(owner, at, at.yaw(), direction.multiply(-0.5D), Rgb.of(0xD8E8FF), 9, FxKind.AESTHETIC, p);
          fx.chord(Sounds.ENTITY_PHANTOM_FLAP, 0.6F, 1.4F, Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 1.6F);
        });
  }
}
