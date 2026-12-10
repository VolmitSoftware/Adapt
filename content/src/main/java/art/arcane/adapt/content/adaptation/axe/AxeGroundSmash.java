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

package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class AxeGroundSmash extends SimpleAdaptation<AxeGroundSmash.Config> {
  public static final Id ID = Id.adapt("axe/ground_smash");
  private final Cooldowns cooldowns = cooldowns();
  private final Map<UUID, Boolean> armedPlayers = playerState();
  private final AxeSmash smasher = new AxeSmash(this, this::rewardSmash);
  private Subscription keys = Subscription.NONE;

  public AxeGroundSmash() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_axe"));
    setInterval(4333);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_axe"))
        .key("challenge_axe_ground_smash_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("netherite_axe"))
        .key("challenge_axe_ground_smash_5")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_axe_ground_smash_500", "axe.ground-smash.mobs-hit", 500, 500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, AxePreferences.IGNORE_PASSIVE, AxePreferences.RESERVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    double f = getLevelPercent(level);
    statLore(v, TextFormat.RED, "+ ", Format.f(getFalloffDamage(f), 1) + " - " + Format.f(getDamage(f), 1), 1);
    statLore(v, TextFormat.RED, "+ ", Format.f(getRadius(f), 1), 2);
    statLore(v, TextFormat.RED, "+ ", Format.pc(getForce(f), 0), 3);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownTime(getLevelPercent(level)) * 50D, 1), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    keys = BindingRoute.hold(this, AxesDeclarations.Bindings.GROUND_SMASH, (PlayerRef p) -> arm(p, true), (PlayerRef p) -> arm(p, false));
  }

  @Override
  public void unregister() {
    keys.cancel();
    keys = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    if (!BindingRoute.vanilla(e.player(), AxesDeclarations.Bindings.GROUND_SMASH)) {
      return;
    }
    arm(e.player(), e.isSneaking());
  }

  private void arm(PlayerRef p, boolean down) {
    UUID playerId = p.uuid();
    if (!down) {
      armedPlayers.remove(playerId);
      return;
    }

    ItemRef mainHand = p.inventory().mainHand();
    int level = getActiveLevel(p);
    long cooldownMs = getCooldownTime(getLevelPercent(level)) * 50L;
    if (shouldArm(true, p.isOnGround(), ItemKinds.isAxe(mainHand), level,
        cooldowns.isReady(playerId, cooldownMs))) {
      armedPlayers.put(playerId, Boolean.TRUE);
    }
  }

  private static boolean held(PlayerRef p) {
    return BindingRoute.vanilla(p, AxesDeclarations.Bindings.GROUND_SMASH) ? p.isSneaking() : BindingRoute.down(p, AxesDeclarations.Bindings.GROUND_SMASH);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (e.to() == null) {
      return;
    }

    PlayerRef p = e.player();
    UUID playerId = p.uuid();
    if (!held(p)) {
      armedPlayers.remove(playerId);
      return;
    }
    if (!p.isOnGround() || armedPlayers.remove(playerId) == null) {
      return;
    }

    ItemRef mainHand = p.inventory().mainHand();
    int level = getActiveLevel(p);
    if (!preference(p, AxePreferences.RESERVE).permits(p.foodLevel()) || !shouldActivate(p.isOnGround(), held(p), ItemKinds.isAxe(mainHand), level)) {
      return;
    }

    long cooldownMs = getCooldownTime(getLevelPercent(level)) * 50L;
    if (!cooldowns.isReady(playerId, cooldownMs)) {
      return;
    }

    cooldowns.mark(playerId, cooldownMs);
    smash(p, level);
  }

  static boolean shouldArm(boolean sneaking, boolean onGround, boolean holdingAxe,
      int level, boolean cooldownReady) {
    return sneaking && !onGround && holdingAxe && level > 0 && cooldownReady;
  }

  static boolean shouldActivate(boolean onGround, boolean sneaking, boolean holdingAxe,
      int level) {
    return onGround && sneaking && holdingAxe && level > 0;
  }

  private void smash(PlayerRef p, int level) {
    double f = getLevelPercent(level);
    double boost = Ironbark.boost(this, p);
    double radius = getRadius(f) * boost;
    Loc center = p.location();
    boolean rippled = smasher.smash(p, center, radius, getDamage(f) * boost, getFalloffDamage(f) * boost, getForce(f),
        getConfig().ignorePassiveMobs || preferenceEnabled(p, AxePreferences.IGNORE_PASSIVE));
    if (rippled) {
      fx(center, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p)
          .chord(Sounds.ENTITY_ZOMBIE_ATTACK_IRON_DOOR, 0.6F, 0.4F, Sounds.ENTITY_TURTLE_EGG_CRACK, 1.0F, 0.4F);
    } else {
      renderSmash(p, center, radius);
    }
  }

  private void rewardSmash(PlayerRef player, List<LivingRef> hits) {
    int totalHits = hits.size();
    addStat(player, "axe.ground-smash.mobs-hit", totalHits);
    if (totalHits >= 5) {
      grantOnce(player, "challenge_axe_ground_smash_5");
    }
    AxeSunder sunder = masterworked(player) ? AxeSunder.of(getSkill()) : null;
    if (sunder != null) {
      for (LivingRef target : hits) {
        AdaptApi.scheduler().runEntity(target, () -> sunder.shred(player, target));
      }
    }
  }

  private void renderSmash(PlayerRef p, Loc center, double radius) {
    GearRigs.shock(this, center, 0.4D, radius, GearRigs.ground(center, GearRigs.DUST), 10, FxKind.FUNCTIONAL, p, GearRigs.EVERYONE);
    timeline(center, FxKind.FUNCTIONAL, p)
        .duration(6)
        .priority(FxPriority.GAMEPLAY)
        .cullRadius(32)
        .frame((fx, tick, progress) -> {
          if (tick == 0) {
            fx.burst(Particles.SMOKE, 6, 0.35D);
            fx.chord(Sounds.ENTITY_ZOMBIE_ATTACK_IRON_DOOR, 0.6F, 0.4F, Sounds.ENTITY_ZOMBIE_ATTACK_IRON_DOOR, 0.5F, 0.1F, Sounds.ENTITY_TURTLE_EGG_CRACK, 1.0F, 0.4F);
          }
        })
        .start();
  }

  /** The Ironbark amounts its joint-effect text names. */
  public Map<String, String> ironbarkValues() {
    return Map.of("boost", Format.pc(getConfig().masteryIronbarkBoostPerHeart, 0));
  }

  public int getCooldownTime(double factor) {
    return (int) (((1D - Math.min(1D, factor)) * getConfig().cooldownTicksInverseLevelMultiplier) + getConfig().cooldownTicksBase);
  }

  public double getRadius(double factor) {
    return getConfig().radiusLevelFactorMultiplier * factor;
  }

  public double getDamage(double factor) {
    return getConfig().damageLevelFactorMultiplier * factor;
  }

  public double getForce(double factor) {
    return (getConfig().forceFactorMultiplier * factor) + getConfig().forceBase;
  }

  public double getFalloffDamage(double factor) {
    return getConfig().falloffFactor * factor;
  }

  @ConfigDescription("Jump then crouch to smash all nearby enemies with your axe.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Exclude passive and neutral mobs from area damage and its secondary effects.", impact = "When enabled, protected mobs do not consume target limits. Direct attacks and player targeting are unchanged.")
    boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Controls Falloff Factor for the Axe Ground Smash adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double falloffFactor = 3;
    @ConfigDoc(value = "Controls Radius Level Factor Multiplier for the Axe Ground Smash adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusLevelFactorMultiplier = 8;
    @ConfigDoc(value = "Controls Damage Level Factor Multiplier for the Axe Ground Smash adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageLevelFactorMultiplier = 8;
    @ConfigDoc(value = "Controls Force Factor Multiplier for the Axe Ground Smash adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double forceFactorMultiplier = 1.15;
    @ConfigDoc(value = "Controls Force Base for the Axe Ground Smash adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double forceBase = 0.27;
    @ConfigDoc(value = "Controls Cooldown Ticks Base for the Axe Ground Smash adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksBase = 80;
    @ConfigDoc(value = "Controls Cooldown Ticks Inverse Level Multiplier for the Axe Ground Smash adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksInverseLevelMultiplier = 225;
    @ConfigDoc(value = "Mastery Ironbark: extra smash radius and damage for each Bark Hide heart spent, as a fraction.", impact = "Higher values make a bark-fed smash wider and harder.")
    double masteryIronbarkBoostPerHeart = 0.2;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }
}
