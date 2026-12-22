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

package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

public class NetherLavaWalker extends SimpleAdaptation<NetherLavaWalker.Config> {
  public static final Id ID = Id.adapt("nether/lava_walker");
  public static final Id SURFACE = ID;
  private static final Rgb ORANGE = Rgb.of(0xFFA500);
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK_DROP = CommonPreferences.toggle("sneak-drop", Text.key("adapt.netherlavawalker.preferences.preference_sneak_drop"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<FoodReserve> FOOD_RESERVE = PlayerPreference.of("food-reserve", FoodReserve.class, FoodReserve.NONE, List.of(
          new PlayerPreference.Choice<>(FoodReserve.NONE, Text.key("adapt.netherlavawalker.preferences.preference_food_reserve_none"), Id.minecraft("bowl"), 1),
          new PlayerPreference.Choice<>(FoodReserve.FOUR, Text.key("adapt.netherlavawalker.preferences.preference_food_reserve_four"), Id.minecraft("bread"), 1),
          new PlayerPreference.Choice<>(FoodReserve.EIGHT, Text.key("adapt.netherlavawalker.preferences.preference_food_reserve_eight"), Id.minecraft("cooked_beef"), 1))).labelled(Text.key("adapt.netherlavawalker.preferences.preference_food_reserve"));

  public NetherLavaWalker() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("magma_block"));
    setInterval(1000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("magma_block"))
        .key("challenge_nether_lava_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_ingot"))
            .key("challenge_nether_lava_25k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_nether_lava_1k", "nether.lava-walker.blocks-walked", 1000, 300);
    registerMilestone("challenge_nether_lava_25k", "nether.lava-walker.blocks-walked", 25000, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SNEAK_DROP, FOOD_RESERVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getStride(level), 0), 1);
    statLore(v, TextFormat.YELLOW, "* ", getHungerCost(level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (NetherLavaWalk.available()) {
      walkSurface(e, p);
      return;
    }
    withAdaptedPlayer(p, e, () -> {
      if (!NetherLavaStride.onFoot(p) || !NetherLavaStride.onLava(p)
          || (preferenceEnabled(p, SNEAK_DROP) && dropping(p))) {
        return;
      }

      int level = getActiveLevel(p);
      int reserve = preference(p, FOOD_RESERVE).ordinal() * 4;
      if ((p.foodLevel() <= 0 || (reserve > 0 && p.foodLevel() - getHungerCost(level) < reserve))) {
        NetherLavaStride.hungry(p);
        return;
      }
      if (getStorageLong(p, "lavaWalkerCooldown", 0L) > System.currentTimeMillis()) {
        return;
      }
      NetherLavaStride.stride(this, p, getStride(level), getHungerCost(level), fireResistTicks(p));
      long now = System.currentTimeMillis();
      long cooldownMillis = getCooldownMillis(level);
      setStorage(p, "lavaWalkerCooldown", now + cooldownMillis);
      HudStatus.cooldown(p.uuid(), this, now, cooldownMillis);
      xp(p, getConfig().xpPerStride);
      addStat(p, "nether.lava-walker.blocks-walked", 1);
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    NetherLavaWalk.forget(e.player().uuid());
    NetherLavaStride.forget(e.player().uuid());
  }

  /** Whether the player is sinking through held lava: sneaking. */
  public static boolean dropping(PlayerRef p) {
    return p.isSneaking();
  }

  /** Lava held solid under the owner: walked at normal speed, hunger charged per block, a crust under each step. */
  private void walkSurface(PlayerMoveEvent e, PlayerRef p) {
    int level = isPlayerEnabled(p) ? getActiveLevel(p) : 0;
    if (level <= 0) {
      NetherLavaWalk.hold(p, SURFACE, false);
      return;
    }
    int reserve = preference(p, FOOD_RESERVE).ordinal() * 4;
    boolean dropping = preferenceEnabled(p, SNEAK_DROP) && dropping(p);
    boolean fed = NetherLavaStride.canStride(p) && p.foodLevel() - getHungerCost(level) >= reserve;
    if (!fed && !dropping && NetherLavaStride.onFoot(p) && NetherLavaStride.onLava(p)) {
      NetherLavaStride.hungry(p);
    }
    boolean held = NetherLavaWalk.hold(p, SURFACE, fed && !dropping);
    boolean walking = held && NetherLavaWalk.walking(p, SURFACE);
    NetherLavaWalk.footing(this, p, SURFACE, walking);
    if (!walking || e.to() == null) {
      return;
    }
    int blocks = NetherLavaWalk.walk(p, SURFACE, e.from(), e.to());
    if (blocks <= 0) {
      return;
    }
    withPlayerThread(p, e, () -> {
      p.setFireTicks(0);
      p.addEffect(EffectInstance.of(FIRE_RESISTANCE, fireResistTicks(p), 0).withParticles(false).withIcon(false));
      for (int block = 0; block < blocks; block++) {
        if (addStatBlock(p, level)) {
          p.setFoodLevel(Math.max(0, p.foodLevel() - getHungerCost(level)));
        }
      }
      NetherLavaWalk.step(this, p);
    });
  }

  /** Counts one walked block; true when it completes a stretch that costs hunger. */
  private boolean addStatBlock(PlayerRef p, int level) {
    addStat(p, "nether.lava-walker.blocks-walked", 1);
    long walked = getStorageLong(p, "lavaWalkerBlocks", 0L) + 1L;
    setStorage(p, "lavaWalkerBlocks", walked);
    if (walked % Math.max(1, getConfig().blocksPerHunger) != 0L) {
      return false;
    }
    xp(p, getConfig().xpPerStride);
    return true;
  }

  private double getStride(int level) {
    return getConfig().strideBase + (getLevelPercent(level) * getConfig().strideFactor);
  }

  /** Fire Resistance ticks a stride or solid-lava step gives; the masterwork perk lengthens it. */
  private int fireResistTicks(PlayerRef p) {
    return masterworked(p) ? getConfig().masterworkFireResistTicks : getConfig().fireResistTicks;
  }

  private int getHungerCost(int level) {
    return Math.max(1, (int) Math.round(getConfig().hungerCostBase - (costLevelPercent(level) * getConfig().hungerCostFactor)));
  }

  private long getCooldownMillis(int level) {
    return Math.max(100, (long) Math.round(getConfig().cooldownMillisBase - (getLevelPercent(level) * getConfig().cooldownMillisFactor)));
  }


  static void strideFx(Adaptation<?> owner, PlayerRef p, Vec3 dir, boolean hadFireResistance) {
    Fx.cue(owner, p.location(), new FxCue(NetherDeclarations.Cues.LAVA_STRIDE, FxArgs.builder()
            .vector("direction", dir).build()), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
        .particle(Particles.LAVA, 2, 0D, 0.1D, 0D, 0.2D, 0D)
        .particle(Particles.FLAME, 2, 0D, 0.1D, 0D, 0.2D, 0.01D)
        .particle(Particles.SMOKE, 2, 0D, 0.1D, 0D, 0.15D, 0.02D)
        .chord(Sounds.BLOCK_FIRE_EXTINGUISH, 0.25F, 1.4F, Sounds.ENTITY_BLAZE_AMBIENT, 0.2F, 1.6F));
    if (!hadFireResistance) {
      Fx.cue(owner, p.location(), FxCue.of(NetherDeclarations.Cues.STRIDE_WARD), FxPriority.TRANSITION,
          FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
            Looks.waveRig(owner, p.location(), 0.3D, 0.8D, 10, ORANGE, FxKind.AESTHETIC, p);
            fallback.sound(Sounds.BLOCK_FIRE_AMBIENT, 0.2F, 1.2F);
          });

    }
  }

  @ConfigDescription("Stride over lava at the cost of hunger.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Stride Base for the Nether Lava Walker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double strideBase = 0.18;
    @ConfigDoc(value = "Controls Stride Factor for the Nether Lava Walker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double strideFactor = 0.6;
    @ConfigDoc(value = "Controls Hunger Cost Base for the Nether Lava Walker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double hungerCostBase = 3;
    @ConfigDoc(value = "Controls Hunger Cost Factor for the Nether Lava Walker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double hungerCostFactor = 2;
    @ConfigDoc(value = "Controls Cooldown Millis Base for the Nether Lava Walker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownMillisBase = 900;
    @ConfigDoc(value = "Controls Cooldown Millis Factor for the Nether Lava Walker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownMillisFactor = 700;
    @ConfigDoc(value = "Controls Fire Resist Ticks for the Nether Lava Walker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int fireResistTicks = 80;
    @ConfigDoc(value = "Masterwork: ticks of Fire Resistance each stride or solid-lava step gives a masterworked player, in place of fireResistTicks.", impact = "Higher values keep masterworked players fireproof longer after leaving lava.")
    int masterworkFireResistTicks = 200;
    @ConfigDoc(value = "Controls Xp Per Stride for the Nether Lava Walker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerStride = 3.5;
    @ConfigDoc(value = "Blocks walked on solid lava for each hunger charge, where lava can be made solid underfoot.", impact = "Higher values make long lava walks cheaper.")
    int blocksPerHunger = 8;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }

  public enum FoodReserve { NONE, FOUR, EIGHT }
}
