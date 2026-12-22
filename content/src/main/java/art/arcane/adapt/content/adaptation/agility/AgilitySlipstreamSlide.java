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
import java.util.Map;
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
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public class AgilitySlipstreamSlide extends SimpleAdaptation<AgilitySlipstreamSlide.Config> {
  public static final Id ID = Id.adapt("agility/slipstream_slide");
  private static final String HUNGRY = "adapt.agility.slipstream_slide.hungry";
  public static final PlayerPreference<Control> CONTROL = PlayerPreference.of("control", Control.class, Control.TAP, List.of(
          new PlayerPreference.Choice<>(Control.TAP, Text.key("adapt.agilityslipstreamslide.preferences.preference_control_tap"), Id.minecraft("feather"), 1),
          new PlayerPreference.Choice<>(Control.HOLD, Text.key("adapt.agilityslipstreamslide.preferences.preference_control_hold"), Id.minecraft("leather_boots"), 1))).labelled(Text.key("adapt.agilityslipstreamslide.preferences.preference_control"));
  public static final PlayerPreference<CommonPreferences.Scale> DURATION = CommonPreferences.scale("duration", Text.key("adapt.agilityslipstreamslide.preferences.preference_duration"));

  private static final double LEGACY_SLIDE_TICKS_BASE = 7D;
  private static final double LEGACY_SLIDE_TICKS_FACTOR = 5D;
  private static final double DEFAULT_SLIDE_TICKS_BASE = 14D;
  private static final double DEFAULT_SLIDE_TICKS_FACTOR = 10D;

  private final Cooldowns slideCooldown = cooldowns();
  private final Cooldowns lastSprint = cooldowns();
  private final AgilitySlide slide = new AgilitySlide(this);
  private final MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_SLIDE);
  private static final List<Consumer<PlayerRef>> SLIDE_WATCHERS = new CopyOnWriteArrayList<>();

  public AgilitySlipstreamSlide() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("ice"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("packed_ice"))
        .key("challenge_agility_slipstream_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("blue_ice"))
            .key("challenge_agility_slipstream_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_agility_slipstream_500", "agility.slipstream-slide.slides", 500, 400);
    registerMilestone("challenge_agility_slipstream_5k", "agility.slipstream-slide.slides", 5000, 1500);
    kernel.onAct(ID, this::slid);
    pulseOwners(() -> 1000L, kernel::hasGrants, (UUID id) -> MotionGrant.live(), this::grantKernel);
  }

  private void grantKernel(PlayerRef p) {
    int level = getActiveLevel(p);
    kernel.sync(p, ID, new MotionTuning(level, Map.of(
        "speed", getSlideForce(level),
        "maxTicks", (double) Math.max(3, (int) (getSlideTicks(level) * preference(p, DURATION).multiplier())),
        "cooldown", (double) Math.max(1L, AgilityRecharge.scale(this, p, SkillAgility.flowCooldown(this, p, getCooldownMillis(level))) / 50L))));
  }

  private void slid(PlayerRef p, MotionResult result) {
    if (result.cue() == null || !AgilityMotionIds.CUE_SLIDE.equals(result.cue().id())) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    AgilityStamina.spend(p, getConfig().hungerCost);
    int maxTicks = Math.max(3, (int) (getSlideTicks(level) * preference(p, DURATION).multiplier()));
    HudStatus.cooldown(p, this, (maxTicks * 50L) + AgilityRecharge.scale(this, p, SkillAgility.flowCooldown(this, p, getCooldownMillis(level))));
    addStat(p, "agility.slipstream-slide.slides", 1);
    SkillAgility.flow(this, p, "slipstream-slide");
    MomentumLine.slid(this, p);
    xp(p, getConfig().xpPerSlide);
    started(p);
    if (level >= getMaxLevel()) {
      slide.slowThroughKernel(p, getSlideTicks(level), getSlowDurationTicks(), slowAmount(getConfig().slowAmplifier));
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CONTROL, DURATION);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    slide.stop(player.player());
  }

  @Override
  public void unregister() {
    super.unregister();
    slide.shutdown();
    kernel.clear(ID);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getSlideForce(level) * 20D, 1), 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownMillis(level), 1), 2);
    v.addLore(TextFormat.LIGHT_PURPLE + " " + Text.key("adapt.agility.slipstream_slide.lore3").resolve());
  }

  @Override
  protected void normalizeLoadedConfig(Config loadedConfig) {
    if (usesLegacySlideDuration(loadedConfig.slideTicksBase, loadedConfig.slideTicksFactor)) {
      loadedConfig.slideTicksBase = DEFAULT_SLIDE_TICKS_BASE;
      loadedConfig.slideTicksFactor = DEFAULT_SLIDE_TICKS_FACTOR;
    }
  }


  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (p.isSprinting()) {
      lastSprint.mark(p.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    if (MotionGrant.live()) {
      return;
    }
    if (!e.isSneaking()) {
      if (preference(e.player(), CONTROL) == Control.HOLD) {
        slide.stop(e.player());
      }
      return;
    }

    PlayerRef p = e.player();
    withAdaptedPlayer(p, e, () -> attemptSlide(p));
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    PlayerRef p = e.player();
    UUID id = p.uuid();
    slide.stop(p);
    lastSprint.clear(id);
    slideCooldown.clear(id);
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    slide.stop(e.player());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerTeleportEvent e) {
    slide.stop(e.player());
  }

  private void attemptSlide(PlayerRef p) {
    if (!slide.accepting() || !AgilitySlide.eligible(p, lastSprint.remaining(p.uuid(), 350L) > 0)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    UUID id = p.uuid();
    long cooldownMillis = AgilityRecharge.scale(this, p, SkillAgility.flowCooldown(this, p, getCooldownMillis(level)));
    if (!slideCooldown.isReady(id, cooldownMillis)) {
      return;
    }

    if (p.foodLevel() <= 0) {
      HudStatus.show(p, this, Text.key(HUNGRY));
      return;
    }

    Vec3 direction = p.location().direction().withY(0);
    if (direction.lengthSquared() <= 1.0E-4D) {
      return;
    }

    slideCooldown.mark(id, cooldownMillis);
    AgilityStamina.spend(p, getConfig().hungerCost);
    slide.launch(p, direction.normalize(), getSlideForce(level),
        Math.max(3, (int) (getSlideTicks(level) * preference(p, DURATION).multiplier())), getSlideFrictionReduction());

    addStat(p, "agility.slipstream-slide.slides", 1);
    SkillAgility.flow(this, p, "slipstream-slide");
    MomentumLine.slid(this, p);
    xp(p, getConfig().xpPerSlide);
    started(p);

    if (level >= getMaxLevel()) {
      slide.slowThrough(p, getSlideTicks(level), getSlowDurationTicks(), slowAmount(getConfig().slowAmplifier));
    }
  }

  /** Whether the player is in a Slipstream Slide slide. */
  public boolean sliding(PlayerRef p) {
    return MotionGrant.live() ? kernel.state(p).phase() == AgilityKernels.SLIDING : slide.sliding(p.uuid());
  }

  /** Called on the player's thread as each Slipstream Slide slide starts. */
  public static Subscription onSlide(Consumer<PlayerRef> watcher) {
    SLIDE_WATCHERS.add(watcher);
    return () -> SLIDE_WATCHERS.remove(watcher);
  }

  private static void started(PlayerRef p) {
    for (Consumer<PlayerRef> watcher : SLIDE_WATCHERS) {
      AdaptApi.scheduler().runEntity(p, () -> watcher.accept(p));
    }
  }

  /** Makes the next slide ready at once; a masterworked Roll Landing calls it after a roll. */
  public void resetCooldown(PlayerRef p) {
    if (getActiveLevel(p) <= 0) {
      return;
    }
    slideCooldown.clear(p.uuid());
    if (kernel.granted(p.uuid())) {
      kernel.charge(p, kernel.state(p).charges(), 0);
    }
    HudStatus.clear(p.uuid(), this, HudGlyph.COOLDOWN);
  }

  private double getSlideForce(int level) {
    return getConfig().slideForceBase + (getLevelPercent(level) * getConfig().slideForceFactor);
  }

  private long getCooldownMillis(int level) {
    return Math.max(getConfig().cooldownMillisFloor,
        Math.round(getConfig().cooldownMillisBase - (getLevelPercent(level) * getConfig().cooldownMillisReduction)));
  }

  private int getSlideTicks(int level) {
    return Math.max(3, (int) Math.round(getConfig().slideTicksBase + (getLevelPercent(level) * getConfig().slideTicksFactor)));
  }

  private double getSlideFrictionReduction() {
    return AgilitySlide.slideFrictionReduction(getConfig().slideFrictionReduction);
  }

  private int getSlowDurationTicks() {
    return slowDurationTicks(getConfig().slowDurationTicks);
  }

  static int slowDurationTicks(int configuredTicks) {
    return Math.max(5, configuredTicks);
  }

  static double slowAmount(int amplifier) {
    return Math.max(-1.0D, -0.15D * (Math.max(0, amplifier) + 1));
  }

  static boolean usesLegacySlideDuration(double baseTicks, double factorTicks) {
    return Double.compare(baseTicks, LEGACY_SLIDE_TICKS_BASE) == 0
        && Double.compare(factorTicks, LEGACY_SLIDE_TICKS_FACTOR) == 0;
  }

  @ConfigDescription("Tap sneak while sprinting to enter a fixed prone pose and slide with reduced ground friction, keeping momentum under 1-block gaps.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base horizontal slide velocity in blocks per tick before level scaling.", impact = "Higher values launch a longer slide; lower values keep it short.")
    double slideForceBase = 0.5;
    @ConfigDoc(value = "Additional slide velocity in blocks per tick granted at max level.", impact = "Higher values widen the slide-distance gain from leveling.")
    double slideForceFactor = 0.45;
    @ConfigDoc(value = "Cooldown between slides in milliseconds at level 0 before scaling.", impact = "Higher values slow slide frequency across all levels.")
    double cooldownMillisBase = 4000;
    @ConfigDoc(value = "Cooldown reduction in milliseconds applied at max level.", impact = "Higher values make leveling shorten the slide cooldown more.")
    double cooldownMillisReduction = 2500;
    @ConfigDoc(value = "Minimum slide cooldown in milliseconds after all reductions.", impact = "Higher values keep a hard floor under slide spam.")
    long cooldownMillisFloor = 1300;
    @ConfigDoc(value = "Base slide prone-pose duration in ticks before level scaling.", impact = "Higher values keep the crawl pose longer per slide.")
    double slideTicksBase = DEFAULT_SLIDE_TICKS_BASE;
    @ConfigDoc(value = "Additional slide prone-pose duration in ticks granted at max level.", impact = "Higher values extend the low-pose window when leveled.")
    double slideTicksFactor = DEFAULT_SLIDE_TICKS_FACTOR;
    @ConfigDoc(value = "Fraction of ground friction removed while the slide is active.", impact = "Higher values preserve more horizontal momentum during the prone slide.")
    double slideFrictionReduction = 0.9;
    @ConfigDoc(value = "Saturation/hunger cost paid per slide.", impact = "Higher values make sliding drain stamina faster.")
    double hungerCost = 1.8;
    @ConfigDoc(value = "Slowness amplifier applied to mobs slid through at max level.", impact = "Higher values slow struck mobs harder; only active at max level.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Duration in ticks of the max-level slow applied to mobs slid through.", impact = "Higher values keep slid mobs slowed longer.")
    int slowDurationTicks = 40;
    @ConfigDoc(value = "Experience granted per successful slide.", impact = "Higher values reward sliding with more skill xp.")
    double xpPerSlide = 3;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 4;
      initialCost = 1;
    }
  }

  public enum Control { TAP, HOLD }


  static void slideFx(Adaptation<?> owner, PlayerRef p, Loc at, Vec3 velocity) {
    Vec3 flat = velocity.withY(0D);
    Vec3 back = flat.lengthSquared() < 1.0E-6D ? Vec3.ZERO : flat.normalize().multiply(-1.4D);
    Fx.cue(owner, p, new FxCue(AgilityMotionIds.CUE_SLIDE, FxArgs.builder().vector("direction", flat).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          Looks.tetherRig(owner, at.add(back.x(), 0.04D, back.z()), at.add(0D, 0.04D, 0D), 10, Rgb.of(0xE0D4BC), FxKind.AESTHETIC, p);
          fx.particle(Particles.blockCrack(at.world().blockAt(at).relative(BlockFace.DOWN).state()), 6, 0, 0.1D, 0, 0.3D, 0.05D)
              .chord(Sounds.BLOCK_LADDER_STEP, 0.6F, 0.6F, Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.4F, 1.5F);
        });
  }
}
