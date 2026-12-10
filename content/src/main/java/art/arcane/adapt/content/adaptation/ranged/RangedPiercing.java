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
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

public class RangedPiercing extends SimpleAdaptation<RangedPiercing.Config> {
  public static final Id ID = Id.adapt("ranged/piercing");
  private static final ProjectileMemo<Integer> PIERCE_HITS = ProjectileMemo.create();
  private static final ProjectileMemo<Boolean> PIERCE_INITIALIZED = ProjectileMemo.create();
  private static final Rgb WHITE = new Rgb(255, 255, 255);

  public RangedPiercing() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.ranged.arrow_piercing");
    setIcon(Id.minecraft("fletching_table"));
    setInterval(4791);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("spectral_arrow"))
        .key("challenge_ranged_piercing_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("spectral_arrow"))
        .key("challenge_ranged_piercing_4")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_ranged_piercing_500", "ranged.piercing.extra-hits", 500, 400);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, RangedPreferences.SHOTS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, level, 1);
  }

  /** Creatures a shot of {@code weapon} from {@code player} would pass through now. */
  int previewPierce(PlayerRef player, Id weapon) {
    int level = getActiveLevel(player);
    return level > 0 && preference(player, RangedPreferences.SHOTS).accepts(weapon) ? level : 0;
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef arrow = e.projectile();
    if (RangedHeartseeker.isSeekingProjectile(arrow)
        || !ShotFilter.projectile(getConfig().projectiles, arrow)
        || isPiercingInitialized(arrow)
        || !(arrow.shooter() instanceof PlayerRef player)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !preference(player, RangedPreferences.SHOTS).accepts(arrow)) {
      return;
    }
    RangedShots.pierce(arrow, level);
    PIERCE_INITIALIZED.set(arrow, true);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (RangedHeartseeker.isSeekingProjectile(e.damager())
        || !(e.damager() instanceof ProjectileRef arrow)
        || !ShotFilter.projectile(getConfig().projectiles, arrow)
        || !(arrow.shooter() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target)
        || !isPiercingInitialized(arrow)
        || arrow.pierceLevel() <= 0
        || isProtectedFriendly(player, target)) {
      return;
    }

    int hits = readHits(arrow) + 1;
    PIERCE_HITS.set(arrow, hits);
    if (hits > 1 && masterworked(player)) {
      e.setDamage(e.damage() * (1D + getConfig().masterworkDamagePerPierce * (hits - 1)));
    }

    Trickshot.hit(player, arrow, target, mastery(player, Trickshot.ID));
    if (hits > 1) {
      AdaptApi.scheduler().runEntity(player, () -> rewardPiercingHitOwned(player, hits));
      emitPierceSpark(player, target, arrow, hits);
    }
    if (hits >= 3) {
      cue(target, new FxCue(RangedFidelity.CUE_PIERCE_STREAK, FxArgs.builder().integer("hits", hits).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
              .column(Particles.ENCHANT, 8, 1.5D)
              .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.5F));
    }
  }

  static int readHits(ProjectileRef arrow) {
    return PIERCE_HITS.getOrDefault(arrow, 0);
  }

  static boolean isPiercingInitialized(ProjectileRef arrow) {
    return PIERCE_INITIALIZED.getOrDefault(arrow, false);
  }

  static void applyPiercingState(ProjectileRef target, boolean initialized, int hits) {
    if (!initialized) {
      return;
    }
    PIERCE_INITIALIZED.set(target, true);
    if (hits > 0) {
      PIERCE_HITS.set(target, hits);
    }
  }

  /** An arrow that passed through one creature into another: the second hit pays, later ones only count. */
  private void rewardPiercingHitOwned(PlayerRef player, int hits) {
    if (!player.isOnline()) {
      return;
    }
    if (hits == 2) {
      xp(player, 5);
    }
    addStat(player, "ranged.piercing.extra-hits", 1);
    if (hits >= 4 && grantOnce(player, "challenge_ranged_piercing_4")) {
      FxPresets.learnCelebration(this, player);
    }
  }

  private void emitPierceSpark(PlayerRef player, LivingRef target, ProjectileRef arrow, int hits) {
    Loc center = target.location().add(0, target.height() * 0.5D, 0);
    Vec3 velocity = arrow.velocity();
    float pitch = 1.0F + (Math.min(hits, 5) * 0.12F);
    if (velocity.lengthSquared() > 1.0E-6D) {
      Vec3 offset = velocity.normalize().multiply(0.6D);
      Loc entry = center.add(offset.multiply(-1D));
      Loc exit = center.add(offset);
      cue(entry, new FxCue(RangedFidelity.CUE_PIERCING, FxArgs.builder()
              .vector("exit", exit.position())
              .integer("hits", hits)
              .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
        GearRigs.streak(this, entry, exit.position(), GearRigs.STEEL, 0.07D, 6, FxKind.AESTHETIC, player, GearRigs.FALLBACK);
        emitter.dustBurst(WHITE, 3, 0.2D, 0.4F)
            .sound(Sounds.ENTITY_ARROW_HIT, 0.8F, pitch);
      });
      return;
    }
    cue(center, new FxCue(RangedFidelity.CUE_PIERCING, FxArgs.builder()
            .vector("exit", center.add(0D, 0.6D, 0D).position())
            .integer("hits", hits)
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .burst(Particles.CRIT, 6, 0.25D)
        .dustBurst(WHITE, 4, 0.2D, 0.4F)
        .sound(Sounds.ENTITY_ARROW_HIT, 0.8F, pitch));
  }


  @ConfigDescription("Projectiles pierce through multiple targets.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Damage fraction an arrow gains for each creature it has already pierced while the skill is masterworked.", impact = "Higher values make each later hit of a piercing shot stronger.")
    double masterworkDamagePerPierce = 0.15;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
