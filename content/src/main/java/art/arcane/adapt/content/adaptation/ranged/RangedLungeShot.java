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

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class RangedLungeShot extends SimpleAdaptation<RangedLungeShot.Config> {
  public static final Id ID = Id.adapt("ranged/lunge_shot");
  private final Map<UUID, Long> kickedAt = playerState();
  /** Players kicked with Skirmisher whose next landing takes no fall damage. */
  private final Map<UUID, Boolean> skirmishing = playerState();
  public RangedLungeShot() {
    super(ID);
    MotionLedger.onReset(this, (RangedLungeShot self, PlayerRef player) -> RangedFidelity.resyncHands(player, () -> {
      if (self.getActiveLevel(player) > 0) {
        self.predict(player);
      }
    }));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("rabbit_hide"));
    setInterval(4859);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("arrow"))
        .key("challenge_ranged_lunge_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("feather"))
            .key("challenge_ranged_lunge_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_ranged_lunge_200", "ranged.lunge-shot.lunges", 200, 300);
    registerMilestone("challenge_ranged_lunge_2500", "ranged.lunge-shot.lunges", 2500, 1000);
  }

  public double getSpeed(double factor) {
    return (factor * getConfig().factor);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, RangedPreferences.SNEAK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getSpeed(getLevelPercent(level)), 0), 1);
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    predict(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    predict(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player()));
  }

  /** Hands the recoil to the player's client, which kicks on the release tick; true when it does. */
  private boolean predict(PlayerRef p) {
    int level = preferenceEnabled(p, RangedPreferences.SNEAK) ? 0 : getActiveLevel(p);
    return RangedFidelity.syncKernel(p, RangedFidelity.KERNEL_LUNGE_SHOT, level,
        Map.of("speed", getSpeed(getLevelPercent(getActiveLevel(p)))));
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef projectile = e.projectile();
    if (RangedHeartseeker.isSeekingProjectile(projectile) || RangedProjectiles.isCopy(projectile)) {
      return;
    }
    if (projectile.shooter() instanceof PlayerRef p) {
      if (preferenceEnabled(p, RangedPreferences.SNEAK) && !p.isSneaking()) {
        return;
      }
      if (ShotFilter.projectile(getConfig().projectiles, projectile)) {
        if (hasActiveAdaptation(p) && !p.isOnGround() && firstThisTick(p)) {
          if (predict(p)) {
            addStat(p, "ranged.lunge-shot.lunges", 1);
          } else {
            Vec3 velocity = p.location().direction().normalize().multiply(getSpeed(getLevelPercent(getActiveLevel(p))));
            p.setVelocity(p.velocity().subtract(velocity));
            addStat(p, "ranged.lunge-shot.lunges", 1);
            Loc launch = p.location().add(0, 1, 0);
            GearRigs.stroke(BrushPath.CUT, this, launch, velocity, 0.3D, 0.9D, GearRigs.CLOUD, 7, FxKind.AESTHETIC, p, GearRigs.EVERYONE);
            GearRigs.streak(this, launch, launch.position().add(velocity.normalize().multiply(1.5D)), GearRigs.CLOUD, 0.1D, 6, FxKind.AESTHETIC, p,
                GearRigs.EVERYONE);
            fx(launch, FxPriority.TRAIL, FxKind.AESTHETIC, p)
                .chord(Sounds.ITEM_ARMOR_EQUIP_TURTLE, 1F, 0.75F, Sounds.ITEM_CROSSBOW_SHOOT, 1F, 1.95F)
                .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 0.9F);
          }
          if (masterworked(p)) {
            p.setFallDistance(0F);
          }
          if (mastery(p, Skirmisher.ID)) {
            skirmishing.put(p.uuid(), true);
          }
        }
      }
    }
  }


  /** Skirmisher: the landing after a kick takes no fall damage. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() == DamageCause.FALL && e.entity() instanceof PlayerRef p && skirmishing.remove(p.uuid()) != null) {
      e.setCancelled(true);
    }
  }

  /** A kicked player who touched down without a damaging fall keeps no protection for a later one. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (!skirmishing.isEmpty() && p.isOnGround() && p.fallDistance() <= 0F) {
      skirmishing.remove(p.uuid());
    }
  }

  /** One kick per shot: a Multishot volley launches all its arrows in the same tick. */
  private boolean firstThisTick(PlayerRef p) {
    long tick = AdaptApi.clock().tick();
    Long last = kickedAt.put(p.uuid(), tick);
    return last == null || last != tick;
  }

  @ConfigDescription("While airborne, firing arrows kicks you backward away from your aim.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Controls Factor for the Ranged Lunge Shot adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double factor = 0.935;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 3;
      initialCost = 1;
    }
  }
}
