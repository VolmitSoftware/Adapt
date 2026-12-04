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
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import java.util.List;
import org.jetbrains.annotations.Nullable;

public class AxeThrowingAxe extends SimpleAdaptation<AxeThrowingAxe.Config> {
  public static final Id ID = Id.adapt("axe/throwing_axe");
  private final AxeThrow throwing = new AxeThrow(this, cooldowns(), new AxeThrow.Rules() {
    @Override
    public AxeThrow.Toss toss(int level, Id axe) {
      double factor = getLevelPercent(level);
      return new AxeThrow.Toss((long) getCooldownMs(factor), getThrowDamage(axe, factor), getThrowSpeed(factor),
          returnsAtLevel(level), getConfig().durabilityCost, getConfig().maxFlightTicks);
    }

    @Override
    public boolean ignorePassiveMobs() {
      return getConfig().ignorePassiveMobs;
    }

    @Override
    public void thrown(PlayerRef player) {
      addStat(player, "axe.throwing-axe.thrown", 1);
    }

    @Override
    public void hit(PlayerRef owner, LivingRef target) {
      addStat(owner, "axe.throwing-axe.hits", 1);
      xp(owner, getConfig().xpPerHit);
    }

    @Override
    public void launchFx(PlayerRef owner, Loc spawn, Vec3 direction, ProjectileRef axe, int flightTicks) {
      Fx.cue(AxeThrowingAxe.this, spawn, new FxCue(AxesDeclarations.CUE_THROW_RELEASE,
              FxArgs.builder().vector("direction", direction).build()),
          FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> {
            GearRigs.halo(AxeThrowingAxe.this, spawn.add(direction.multiply(0.6D)), direction, 0.15D, 0.7D, GearRigs.STEEL, 6, FxKind.AESTHETIC, owner,
                GearRigs.FALLBACK);
            fallback.chord(Sounds.ITEM_TRIDENT_THROW, 0.8F, 1.2F, Sounds.ITEM_AXE_STRIP, 0.4F, 0.7F);
          });
      FxAttach trail = Fx.attach(AxeThrowingAxe.this, axe, new FxCue(AxesDeclarations.CUE_THROW_TRAIL, FxArgs.EMPTY), FxKind.AESTHETIC, owner);
      if (trail.active()) {
        AdaptApi.scheduler().runEntity(axe, trail::end, flightTicks, trail::end);
      } else {
        timeline(axe, FxKind.AESTHETIC, owner)
            .duration(flightTicks)
            .priority(FxPriority.TRAIL)
            .cullRadius(40)
            .frame((f, tick, progress) -> {
              f.particle(Particles.CRIT, 2, 0D, 0D, 0D, 0.05D, 0.0D);
              if ((tick & 1) == 0) {
                f.particle(Particles.SMOKE, 1, 0D, 0D, 0D, 0.02D, 0.0D);
              }
            })
            .start();
      }
    }

    @Override
    public void breakFx(PlayerRef owner, Loc impact) {
      Fx.cue(AxeThrowingAxe.this, impact, new FxCue(AxesDeclarations.CUE_AXE_SHATTER, FxArgs.EMPTY),
          FxPriority.TRANSITION, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> fallback
              .burst(Particles.SMOKE, 6, 0.25D)
              .sound(Sounds.ENTITY_ITEM_BREAK, 0.8F, 0.9F));
    }

    @Override
    public void hitFx(PlayerRef owner, LivingRef target) {
      Fx.cue(AxeThrowingAxe.this, target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(AxesDeclarations.CUE_THROW_HIT,
              FxArgs.builder().vector("direction", AxeThrow.hitDirection(owner, target)).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> fallback
              .burst(Particles.CRIT, 8, 0.35D)
              .chord(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.8F, 1.0F, Sounds.ITEM_AXE_STRIP, 0.4F, 0.8F));
    }

    @Override
    public void struck(PlayerRef owner, LivingRef target, ItemRef thrown) {
      hitFx(owner, target);
      if (target.isDead() && masterworked(owner)) {
        Id axe = thrown.type();
        AdaptApi.scheduler().runEntity(owner, () -> AxeThrow.scaleCooldown(owner, axe, 0D));
      }
    }

    @Override
    public @Nullable AxeThrow.ReturnSweep returnSweep(PlayerRef owner) {
      return masterworked(owner) ? new AxeThrow.ReturnSweep(getConfig().masterworkReturnTargets,
          getConfig().masterworkReturnDamageRatio, getConfig().masterworkReturnPathWidth,
          getConfig().masterworkReturnDurabilityPerHit) : null;
    }

    @Override
    public void returnFx(PlayerRef owner) {
      Fx.cue(AxeThrowingAxe.this, owner.eyeLocation(), new FxCue(AxesDeclarations.CUE_THROW_RETURN, FxArgs.EMPTY),
          FxPriority.TRANSITION, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> fallback
              .burst(Particles.ENCHANT, 8, 0.3D)
              .chord(Sounds.ITEM_TRIDENT_RETURN, 0.7F, 1.1F, Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4F, 1.4F));
    }
  });

  public AxeThrowingAxe() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_axe"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_axe"))
        .key("challenge_axe_throw_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_axe"))
            .key("challenge_axe_throw_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_axe_throw_500", "axe.throwing-axe.hits", 500, 500);
    registerMilestone("challenge_axe_throw_5k", "axe.throwing-axe.hits", 5000, 1800);
  }

  @Override
  protected void onRuntimeActivated() {
    throwing.activate();
  }

  @Override
  public void unregister() {
    throwing.close();
    super.unregister();
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return BindingRoute.preferences(List.of(CommonPreferences.ENABLED, AxePreferences.SNEAK, AxePreferences.IGNORE_PASSIVE),
        AxePreferences.SNEAK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    double f = getLevelPercent(level);
    statLore(v, TextFormat.RED, "+ ", Format.f(getDamageMultiplier(f), 2), 1);
    statLore(v, TextFormat.GREEN, "+ ", Format.f(getThrowSpeed(f), 2), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownMs(f), 1), 3);
    if (returnsAtLevel(level)) {
      v.addLore(TextFormat.AQUA + "" + Text.key("adapt.axe.throwing_axe.lore4").resolve());
    }
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    throwing.interact(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef p = e.player();
    if (!ItemKinds.isAxe(p.inventory().mainHand()) || getActiveLevel(p) <= 0) {
      return;
    }

    throwing.blockBroken(p);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    throwing.projectileHit(e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityRemoveEvent e) {
    throwing.entityRemoved(e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityDamageByEntityEvent e) {
    throwing.entityDamaged(e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void onThrownStrike(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef owner) || !(e.entity() instanceof LivingRef target)
        || !throwing.isThrowDamage(e) || !masterworked(owner)) {
      return;
    }
    AxeShieldSplitter splitter = AxeShieldSplitter.of(getSkill());
    if (splitter != null) {
      splitter.splitThrown(e, owner, target);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityDeathEvent e) {
    throwing.entityDied(e);
    PlayerRef killer = e.killer();
    if (killer == null || e.platformCancelled() || !masterworked(killer) || getActiveLevel(killer) <= 0) {
      return;
    }
    ItemRef held = killer.inventory().mainHand();
    if (ItemKinds.isAxe(held)) {
      Id axe = held.type();
      AdaptApi.scheduler().runEntity(killer, () -> AxeThrow.scaleCooldown(killer, axe, 0D));
    }
  }

  @Handle(ignoreCancelled = false)
  public void on(PlayerJoinEvent event) {
    throwing.joined(event.player());
  }

  @Handle(ignoreCancelled = false)
  public void on(PlayerQuitEvent event) {
    throwing.quit(event.player());
  }

  private boolean returnsAtLevel(int level) {
    return getLevelPercent(level) >= getConfig().returnUnlockLevelPercent;
  }

  private double getThrowSpeed(double factor) {
    return getConfig().throwSpeedBase + (factor * getConfig().throwSpeedFactor);
  }

  private double getDamageMultiplier(double factor) {
    return getConfig().damageMultiplierBase + (factor * getConfig().damageMultiplierFactor);
  }

  private double getThrowDamage(Id axe, double factor) {
    return AxeThrow.meleeBaseDamage(axe) * getDamageMultiplier(factor);
  }

  private double getCooldownMs(double factor) {
    return Math.max(250D, getConfig().cooldownMsBase - (factor * getConfig().cooldownMsLevelReduction));
  }

  @ConfigDescription("Left-click air with an axe to hurl it as a spinning projectile that deals its melee damage.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Exclude passive and neutral mobs from thrown axe impacts after a ricochet.", impact = "When enabled, bounced axes cannot damage protected mobs. Direct throws and player targeting are unchanged.")
    boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Base fraction of the axe's melee damage dealt on a throw hit.", impact = "Higher values make thrown axes hit harder at every level.")
    double damageMultiplierBase = 0.6;
    @ConfigDoc(value = "Extra melee-damage fraction added by leveling this adaptation.", impact = "Higher values reward leveling with stronger throws.")
    double damageMultiplierFactor = 0.6;
    @ConfigDoc(value = "Base flight velocity of a thrown axe in blocks per tick.", impact = "Higher values make thrown axes travel faster and flatter.")
    double throwSpeedBase = 1.2;
    @ConfigDoc(value = "Extra flight velocity added by leveling this adaptation.", impact = "Higher values increase throw speed scaling with level.")
    double throwSpeedFactor = 0.8;
    @ConfigDoc(value = "Base throw cooldown in milliseconds before level scaling.", impact = "Higher values slow how often axes can be thrown.")
    double cooldownMsBase = 1200;
    @ConfigDoc(value = "Milliseconds of cooldown removed at maximum level.", impact = "Higher values let higher levels throw more frequently.")
    double cooldownMsLevelReduction = 600;
    @ConfigDoc(value = "Durability spent from the axe on each throw.", impact = "Higher values wear thrown axes out faster.")
    int durabilityCost = 3;
    @ConfigDoc(value = "Ticks a thrown axe stays airborne before it is recovered automatically.", impact = "Higher values let throws travel farther before auto-recovery.")
    int maxFlightTicks = 80;
    @ConfigDoc(value = "Level progress required before thrown axes return to your hand.", impact = "Lower values unlock the auto-return at an earlier level.")
    double returnUnlockLevelPercent = 1.0;
    @ConfigDoc(value = "XP granted per thrown-axe hit on an entity.", impact = "Higher values accelerate skill progression from throwing.")
    double xpPerHit = 6;
    @ConfigDoc(value = "Most creatures a returning axe strikes on its way back while the Axes skill is masterworked.", impact = "Higher values cut through larger crowds on the way back.")
    int masterworkReturnTargets = 8;
    @ConfigDoc(value = "Fraction of the throw damage each creature on the return path takes while masterworked.", impact = "Higher values make the return hit harder.")
    double masterworkReturnDamageRatio = 0.5;
    @ConfigDoc(value = "How far from the line between the impact and you a creature is struck on the return, in blocks.", impact = "Higher values widen the return path.")
    double masterworkReturnPathWidth = 1.25;
    @ConfigDoc(value = "Axe durability each creature struck on the return costs while masterworked.", impact = "Higher values wear the axe faster; the return never breaks it.")
    int masterworkReturnDurabilityPerHit = 1;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 4;
      initialCost = 2;
    }
  }
}
