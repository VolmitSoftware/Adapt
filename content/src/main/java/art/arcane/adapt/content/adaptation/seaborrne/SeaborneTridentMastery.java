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
import art.arcane.adapt.api.content.SimpleAdaptation;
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
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

public class SeaborneTridentMastery extends SimpleAdaptation<SeaborneTridentMastery.Config> {
  public static final Id ID = Id.adapt("seaborne/trident_mastery");
  public static final PlayerPreference<CommonPreferences.Toggle> RECALL = CommonPreferences.toggle("recall", Text.key("adapt.seabornetridentmastery.preferences.preference_recall"), CommonPreferences.Toggle.ON);

  private static final DataKey<Integer> MASTERY_LEVEL_KEY = DataKey.adapt("seaborne_trident_mastery_level", DataCodecs.INT);

  private final SeaborneTridents tridents = new SeaborneTridents(this, MASTERY_LEVEL_KEY, new SeaborneTridents.Recall() {
    @Override
    public boolean enabled(PlayerRef thrower) {
      return getConfig().enableRecall && preferenceEnabled(thrower, RECALL);
    }

    @Override
    public double speed(int level) {
      return getRecallSpeed(level);
    }

    @Override
    public int graceTicks(int level) {
      return getFlightGraceTicks(level);
    }

    @Override
    public void returning(PlayerRef thrower, Loc tridentLocation) {
      cue(tridentLocation, new FxCue(SeaborneDeclarations.Cues.TRIDENT_WAKE, FxArgs.builder().flag("chime", true).build()), FxPriority.TRAIL, FxKind.AESTHETIC, thrower, (FxEmitter fallback) -> fallback
          .particle(Particles.BUBBLE, 2, 0D, 0D, 0D, 0.1D, 0.02D)
          .sound(Sounds.ITEM_TRIDENT_RETURN, 0.25F, 1.4F));
    }
  });
  /** The item cooldown Tidecaller's surge waits on. */
  private static final Id HEART_OF_THE_SEA = Id.minecraft("heart_of_the_sea");

  public SeaborneTridentMastery() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.seaborn.trident_mastery");
    setIcon(Id.minecraft("trident"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("trident"))
        .key("challenge_seaborne_trident_250")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("heart_of_the_sea"))
            .key("challenge_seaborne_trident_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_seaborne_trident_250", "seaborne.trident-mastery.trident-hits", 250, 400);
    registerMilestone("challenge_seaborne_trident_2500", "seaborne.trident-mastery.trident-hits", 2500, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, RECALL);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getDamageBonus(level), 0), 1);
    statLore(v, Format.f(getRecallSpeed(level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    SeaborneTridents.Hit hit = tridents.resolveHit(e);
    if (hit == null) {
      return;
    }

    SeaborneTridents.strike(e, getDamageBonus(hit.level()));
    cue(e.entity().location().add(0D, 1.0D, 0D), new FxCue(SeaborneDeclarations.Cues.TRIDENT_STRIKE, FxArgs.builder().vector("direction", e.entity().location().position().subtract(hit.attacker().location().position())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, hit.attacker(), (FxEmitter fallback) -> fallback
        .particle(Particles.CRIT, 8, 0D, 0D, 0D, 0.35D, 0.1D)
        .particle(Particles.BUBBLE, 6, 0D, 0D, 0D, 0.3D, 0.05D)
        .sound(Sounds.ITEM_TRIDENT_HIT, 0.6F, 1.1F));
    boolean thrown = hit.trident() != null;
    AdaptApi.scheduler().runEntity(hit.attacker(), () -> rewardHitOwned(hit.attacker(), thrown));
  }

  private void rewardHitOwned(PlayerRef attacker, boolean thrown) {
    if (!attacker.isOnline() || getActiveLevel(attacker) <= 0) {
      return;
    }
    addStat(attacker, "seaborne.trident-mastery.trident-hits", 1);
    if (thrown && masterworked(attacker)) {
      attacker.setCooldown(HEART_OF_THE_SEA, 0);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef trident = e.projectile();
    if (!SeaborneTridents.TRIDENT.equals(trident.type()) || !(trident.shooter() instanceof PlayerRef p)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level > 0) {
      tridents.launch(trident, p, level, Math.max(2, (int) Math.round(getConfig().recallDelayTicks)));
    }
  }

  private int getFlightGraceTicks(int level) {
    return Math.max(10, (int) Math.round(getConfig().flightGraceTicksBase - (getLevelPercent(level) * getConfig().flightGraceTicksReduction)));
  }

  private double getDamageBonus(int level) {
    return SeaborneTridents.damageBonus(getConfig().damageBonusBase, getConfig().damageBonusFactor, getLevelPercent(level));
  }

  private double getRecallSpeed(int level) {
    return SeaborneTridents.recallSpeed(getConfig().recallSpeedBase, getConfig().recallSpeedFactor, getLevelPercent(level));
  }

  @ConfigDescription("Tridents deal bonus damage and home back to you faster after a throw.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base bonus trident damage as a fraction.", impact = "Higher values increase trident damage at low levels.")
    double damageBonusBase = 0.15;
    @ConfigDoc(value = "Additional bonus trident damage fraction gained across levels.", impact = "Higher values greatly increase trident damage at higher levels.")
    double damageBonusFactor = 0.45;
    @ConfigDoc(value = "Base velocity applied when a thrown trident homes back to you.", impact = "Higher values pull thrown tridents back faster at low levels.")
    double recallSpeedBase = 0.8;
    @ConfigDoc(value = "Additional recall velocity gained across levels.", impact = "Higher values recover tridents much faster at higher levels.")
    double recallSpeedFactor = 1.2;
    @ConfigDoc(value = "Ticks a thrown trident is allowed to fly before recall forces its return.", impact = "Higher values let tridents travel farther before homing back at low levels.")
    double flightGraceTicksBase = 50;
    @ConfigDoc(value = "Flight grace ticks removed at max level.", impact = "Higher values make higher levels begin the return sooner.")
    double flightGraceTicksReduction = 30;
    @ConfigDoc(value = "Delay in ticks before recall first evaluates a thrown trident.", impact = "Higher values wait longer before the trident may begin returning.")
    double recallDelayTicks = 5;
    @ConfigDoc(value = "Enables the trident recall/homing return behavior.", impact = "Set to false to keep only the bonus damage without homing return.")
    boolean enableRecall = true;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }
}
