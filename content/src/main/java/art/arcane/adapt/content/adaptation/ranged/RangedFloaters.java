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

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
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
import art.arcane.adapt.api.projectile.ProjectileCooperativeKeys;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class RangedFloaters extends SimpleAdaptation<RangedFloaters.Config> {
  public static final Id ID = Id.adapt("ranged/floaters");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private final Cooldowns hobbled = cooldowns();
  private final DataKey<Integer> shotLevelKey;
  private final DataKey<String> shotOwnerKey;
  private final DataKey<String> shotTargetsKey;

  public RangedFloaters() {
    super(ID);
    shotLevelKey = DataKey.adapt("ranged_floaters_level", DataCodecs.INT);
    shotOwnerKey = DataKey.adapt("ranged_floaters_owner", DataCodecs.STRING);
    shotTargetsKey = DataKey.adapt("ranged_floaters_preference", DataCodecs.STRING);
    ProjectileCooperativeKeys.register(shotLevelKey.id(), shotOwnerKey.id(), shotTargetsKey.id());
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("shulker_shell"));
    setInterval(2400);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shulker_shell"))
        .key("challenge_ranged_floaters_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_ranged_floaters_200", "ranged.floaters.targets-levitated", 200, 300);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, RangedPreferences.SNEAK, RangedPreferences.TARGETS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getProcChance(level), 0), 1);
    statLore(v, Format.duration(getDurationTicks(level) * 50D, 1), 2);
    statLore(v, (1 + getAmplifier(level)), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef projectile = e.projectile();
    if (RangedHeartseeker.isSeekingProjectile(projectile)
        || !ShotFilter.projectile(getConfig().projectiles, projectile)
        || !(projectile.shooter() instanceof PlayerRef player)) {
      return;
    }

    int level = getActiveLevel(player);
    if (level <= 0 || (preferenceEnabled(player, RangedPreferences.SNEAK) && !player.isSneaking()
        && !HobblingShots.midAir(this, player))) {
      return;
    }

    DataHolder data = projectile.data();
    data.set(shotLevelKey, level);
    data.set(shotOwnerKey, player.uuid().toString());
    data.set(shotTargetsKey, preference(player, RangedPreferences.TARGETS).name());
    HobblingShots.fired(this, player, projectile);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (RangedHeartseeker.isSeekingProjectile(e.damager())
        || !(e.damager() instanceof ProjectileRef projectile)
        || !(e.entity() instanceof LivingRef target)) {
      return;
    }

    ShotAuthorization authorization = readShotAuthorization(projectile);
    if (authorization == null || isProtectedTarget(authorization.ownerId(), target)) {
      return;
    }

    String selection = projectile.data().get(shotTargetsKey);
    if (selection != null && !RangedPreferences.Targets.valueOf(selection).accepts(target)) {
      return;
    }
    int level = authorization.level();
    PlayerRef owner = AdaptApi.platform().host().player(authorization.ownerId());
    boolean juggled = owner != null && target.hasEffect(LEVITATION) && masterworked(owner);
    if (!juggled && !HobblingShots.sure(this, hobbled, owner, projectile)
        && ThreadLocalRandom.current().nextDouble() > getProcChance(level)) {
      return;
    }

    RangedSnares.levitate(target, getDurationTicks(level), getAmplifier(level));

    int amp = getAmplifier(level);
    cue(target, new FxCue(RangedFidelity.CUE_FLOATERS, FxArgs.builder().integer("amp", amp).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, owner, (FxEmitter emitter) -> {
          GearRigs.crown(this, target.location(), 0.3D, 0.7D + (amp * 0.2D), 1.2D, Id.minecraft("white_stained_glass"), 12, FxKind.AESTHETIC, owner,
              GearRigs.FALLBACK);
          emitter.column(Particles.END_ROD, 4, 2.2D).sound(Sounds.ENTITY_PHANTOM_FLAP, 0.4F, 1.6F);
        });
    rewardProc(authorization.ownerId());
  }

  private ShotAuthorization readShotAuthorization(ProjectileRef projectile) {
    DataHolder data = projectile.data();
    Integer level = data.get(shotLevelKey);
    String owner = data.get(shotOwnerKey);
    if (level == null || level <= 0 || owner == null) {
      return null;
    }
    try {
      return new ShotAuthorization(UUID.fromString(owner), level);
    } catch (IllegalArgumentException ignored) {
      return null;
    }
  }

  private boolean isProtectedTarget(UUID ownerId, LivingRef target) {
    if (isProtectedFriendly(null, target)) {
      return true;
    }
    UUID tamer = target.tameOwner();
    return tamer != null && ownerId.equals(tamer);
  }

  private void rewardProc(UUID ownerId) {
    PlayerRef owner = AdaptApi.platform().host().player(ownerId);
    if (owner != null) {
      AdaptApi.scheduler().runEntity(owner, () -> rewardProcOwned(owner));
    }
  }

  private void rewardProcOwned(PlayerRef owner) {
    if (!owner.isOnline() || !isRuntimeRegistered() || getActiveLevel(owner) <= 0) {
      return;
    }
    addStat(owner, "ranged.floaters.targets-levitated", 1);
    xp(owner, getConfig().skillXpOnProc);
  }

  private double getProcChance(int level) {
    return Math.min(getConfig().maxChance, getConfig().chanceBase + (getLevelPercent(level) * getConfig().chanceFactor));
  }

  public int getDurationTicks(int level) {
    return Math.max(20, (int) Math.round(getConfig().durationTicksBase + (getLevelPercent(level) * getConfig().durationTicksFactor)));
  }

  public int getAmplifier(int level) {
    return Math.max(0, (int) Math.floor(getLevelPercent(level) * getConfig().maxAmplifier));
  }

  private record ShotAuthorization(UUID ownerId, int level) {
  }

  @ConfigDescription("Projectiles have a chance to apply levitation to targets.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ANY);
    @ConfigDoc(value = "Controls Chance Base for the Ranged Floaters adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double chanceBase = 0.12;
    @ConfigDoc(value = "Controls Chance Factor for the Ranged Floaters adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double chanceFactor = 0.58;
    @ConfigDoc(value = "Controls Max Chance for the Ranged Floaters adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxChance = 0.8;
    @ConfigDoc(value = "Controls Duration Ticks Base for the Ranged Floaters adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double durationTicksBase = 26.0;
    @ConfigDoc(value = "Controls Duration Ticks Factor for the Ranged Floaters adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double durationTicksFactor = 110.0;
    @ConfigDoc(value = "Controls Max Amplifier for the Ranged Floaters adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxAmplifier = 1.0;
    @ConfigDoc(value = "Controls Skill Xp On Proc for the Ranged Floaters adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double skillXpOnProc = 8.0;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 6;
      initialCost = 2;
    }
  }
}
