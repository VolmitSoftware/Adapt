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

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;
import java.util.Set;

public class ChronosAccelerate extends SimpleAdaptation<ChronosAccelerate.Config> {
  public static final Id ID = Id.adapt("chronos/accelerate");
  public static final Set<Id> FURNACE_TYPES = Set.of(Id.minecraft("furnace"), Id.minecraft("blast_furnace"), Id.minecraft("smoker"));
  public static final Id BREWING_STAND = Id.minecraft("brewing_stand");
  public static final PlayerPreference<CommonPreferences.Toggle> CROPS = CommonPreferences.toggle("crops", Text.key("adapt.chronos.preferences.chronosaccelerate.crops"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> FURNACES = CommonPreferences.toggle("furnaces", Text.key("adapt.chronos.preferences.chronosaccelerate.furnaces"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> BREWING = CommonPreferences.toggle("brewing", Text.key("adapt.chronos.preferences.chronosaccelerate.brewing"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Scale> RADIUS = CommonPreferences.scale("radius", Text.key("adapt.chronos.preferences.chronosaccelerate.radius"));

  private final ChronosAura.Tuning tuning = new ChronosAura.Tuning() {
    @Override
    public long pulseIntervalMillis() {
      return getConfig().pulseIntervalMillis;
    }

    @Override
    public int maxPlayersPerPass() {
      return getConfig().maxPlayersPerPass;
    }

    @Override
    public int maxSamplesPerPass() {
      return getConfig().maxSamplesPerPass;
    }

    @Override
    public int samples(int level) {
      return getSamples(level);
    }

    @Override
    public double radius(int level) {
      return getRadius(level);
    }

    @Override
    public double radiusScale(PlayerRef player) {
      return preference(player, RADIUS).multiplier();
    }

    @Override
    public double growChance(int level) {
      return getGrowChance(level);
    }

    @Override
    public double cookBoost(int level) {
      return getCookBoostFraction(level);
    }

    @Override
    public boolean crops(PlayerRef player) {
      return preferenceEnabled(player, CROPS);
    }

    @Override
    public boolean furnaces(PlayerRef player) {
      return preferenceEnabled(player, FURNACES);
    }

    @Override
    public boolean brewing(PlayerRef player) {
      return preferenceEnabled(player, BREWING);
    }

    @Override
    public int babyAgeTicks(PlayerRef player) {
      return masterworked(player) ? getConfig().masterworkBabyAgeTicks : 0;
    }

    @Override
    public int maxBabiesPerPulse() {
      return getConfig().masterworkMaxBabiesPerPulse;
    }

    @Override
    public void accelerated(PlayerRef player, int count) {
      addStat(player, "chronos.accelerate.blocks-accelerated", count);
      xpSilent(player, count * getConfig().xpPerAcceleratedBlock, "chronos:accelerate");
    }
  };
  private final ChronosAura aura = new ChronosAura(this, tuning, playerState());

  public ChronosAccelerate() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("sugar"));
    setInterval(getConfig().pulseIntervalMillis);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("sugar"))
        .key("challenge_chronos_accelerate_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_chronos_accelerate_1k", "chronos.accelerate.blocks-accelerated", 1000, 600);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CROPS, FURNACES, BREWING, RADIUS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRadius(level), 1), 1);
    statLore(v, TextFormat.YELLOW, "+ ", Math.round(getGrowChance(level) * 100D) + "%", 2);
    statLore(v, TextFormat.GRAY, "* ", Math.round(getCookBoostFraction(level) * 100D) + "%", 3);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    aura.forget(e.player().uuid());
  }

  /**
   * The tick rate {@code owner}'s aura gives {@code block}: the sped-up factor inside the aura's reach, 1 outside it or
   * without Accelerate.
   */
  public double speedAt(PlayerRef owner, BlockRef block) {
    int level = getActiveLevel(owner);
    Loc center = owner.location();
    if (level <= 0 || !block.location().sameWorld(center)) {
      return 1D;
    }
    int radius = Math.max(1, (int) Math.round(tuning.radius(level) * tuning.radiusScale(owner)));
    boolean inside = Math.abs(block.x() - center.blockX()) <= radius && Math.abs(block.z() - center.blockZ()) <= radius
        && Math.abs(block.y() - center.blockY()) <= 2;
    return inside ? Math.max(1D, tuning.realFactor(level)) : 1D;
  }

  private double getRadius(int level) {
    return getConfig().baseRadius + (Math.max(1, level) * getConfig().radiusPerLevel);
  }

  public double getGrowChance(int level) {
    return Math.max(0D, Math.min(1D, getConfig().baseGrowChance + (Math.max(1, level) * getConfig().growChancePerLevel)));
  }

  private int getSamples(int level) {
    return Math.min(getConfig().maxSamplesPerPulse, getConfig().baseSamplesPerPulse + level);
  }

  public double getCookBoostFraction(int level) {
    return Math.min(getConfig().maxCookBoostFraction,
        getConfig().baseCookBoostFraction + (Math.max(1, level) * getConfig().cookBoostFractionPerLevel));
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    aura.tick();
  }

  public static void cropFx(Adaptation<?> owner, WorldRef world, int x, int y, int z, PlayerRef cause) {
    cropFx(owner, world, x, y, z, cause, ChronosCues.AURA);
  }

  /** As {@link #cropFx(Adaptation, WorldRef, int, int, int, PlayerRef)}, drawn for cue clients as {@code cue}. */
  public static void cropFx(Adaptation<?> owner, WorldRef world, int x, int y, int z, PlayerRef cause, Id cue) {
    Loc at = new Loc(world, x + 0.5, y + 0.9, z + 0.5);
    ChronosCues.play(owner, at, cue, FxPriority.AMBIENT, FxKind.AESTHETIC, cause, (FxEmitter cueFx) -> {
      cueFx.particle(ChronosCues.fallingSand(), 2, 0, 0.3D, 0, 0.12D, 0)
          .sound(Sounds.BLOCK_LEVER_CLICK, 0.2F, 1.8F);
      ChronosCues.handRig(owner, at, cause, 0.32D, 8);
    });
  }

  /** How high the top face of a sped-up station sits above its block's floor. */
  static double stationTop(Id type) {
    String path = type == null ? "" : type.path();
    if (path.equals("brewing_stand")) {
      return 0.875D;
    }
    return path.endsWith("campfire") ? 0.4375D : 1.0D;
  }

  public static void stationFx(Adaptation<?> owner, WorldRef world, int x, int y, int z, boolean furnace, PlayerRef cause) {
    double top = stationTop(world.blockAt(x, y, z).type());
    ChronosCues.play(owner, new Loc(world, x + 0.5, y + top, z + 0.5), ChronosCues.AURA, FxPriority.AMBIENT, FxKind.AESTHETIC, cause,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.ENCHANT, 2, 0, 0.3D, 0, 0.25D, 0.02D)
        .particle(furnace ? Particles.SMOKE : Particles.SPLASH, 1, 0, 0.3D, 0, 0.1D, 0.01D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.3F, 1.6F));
  }

  @Override
  protected void onConfigReload(Config previousConfig, Config newConfig) {
    super.onConfigReload(previousConfig, newConfig);
    setInterval(Math.max(1L, newConfig.pulseIntervalMillis));
  }

  @ConfigDescription("Passively accelerate time around you, steadily growing nearby crops and speeding furnaces and brewing stands.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Milliseconds between acceleration pulses.", impact = "Lower values pulse more often at more server cost.")
    long pulseIntervalMillis = 1000;
    @ConfigDoc(value = "Base aura radius in blocks.", impact = "Higher values sample blocks from a wider area.")
    double baseRadius = 4;
    @ConfigDoc(value = "Extra aura radius per adaptation level.", impact = "Higher values make leveling widen the aura faster.")
    double radiusPerLevel = 0.8;
    @ConfigDoc(value = "Base number of random block columns sampled per pulse; each column is the five blocks from two above the feet to two below.", impact = "Higher values accelerate more blocks at more server cost.")
    int baseSamplesPerPulse = 6;
    @ConfigDoc(value = "Hard cap on block columns sampled per pulse.", impact = "Higher values raise the per pulse work ceiling.")
    int maxSamplesPerPulse = 16;
    @ConfigDoc(value = "Maximum learned players prepared in one acceleration pass.", impact = "Higher values refresh more players immediately; lower values spread owner-thread scheduling across passes.")
    int maxPlayersPerPass = 512;
    @ConfigDoc(value = "Maximum block-region jobs admitted by one acceleration pass.", impact = "Higher values preserve more simultaneous aura pulses; lower values shed work sooner under extreme populations.")
    int maxSamplesPerPass = 8192;
    @ConfigDoc(value = "Base chance for a sampled crop to advance one growth stage.", impact = "Higher values grow crops faster.")
    double baseGrowChance = 0.45;
    @ConfigDoc(value = "Extra crop growth chance per adaptation level.", impact = "Higher values make leveling grow crops faster.")
    double growChancePerLevel = 0.07;
    @ConfigDoc(value = "Base fraction of total cook or brew time fast-forwarded per pulse hit.", impact = "Higher values complete cooks and brews in fewer pulses.")
    double baseCookBoostFraction = 0.25;
    @ConfigDoc(value = "Extra cook fast-forward fraction per adaptation level.", impact = "Higher values make leveling speed cooking faster.")
    double cookBoostFractionPerLevel = 0.07;
    @ConfigDoc(value = "Hard cap on the cook fast-forward fraction per pulse hit.", impact = "Higher values allow nearly instant cooks at high levels.")
    double maxCookBoostFraction = 0.6;
    @ConfigDoc(value = "XP granted per accelerated block.", impact = "Higher values grant more skill XP from the aura.")
    double xpPerAcceleratedBlock = 0.05;
    @ConfigDoc(value = "Masterworked: ticks each pulse ages the baby animals inside the aura toward adulthood.", impact = "Higher values grow babies up faster.")
    int masterworkBabyAgeTicks = 200;
    @ConfigDoc(value = "Masterworked: most baby animals one pulse ages.", impact = "Higher values age more of a herd at more server cost.")
    int masterworkMaxBabiesPerPulse = 8;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
