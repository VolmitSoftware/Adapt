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

package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerRespawnEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

public class UnarmedPower extends SimpleAdaptation<UnarmedPower.Config> {
  public static final Id ID = Id.adapt("unarmed/power");
  static final String SLOT_POWER = "power";
  private static final String SLOT_MASTERWORK_SPEED = "masterwork_speed";
  private static final long REFRESH_DURATION_TICKS = 180L;
  private final Map<UUID, Boolean> lit = playerState();

  public UnarmedPower() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_ingot"));
    setInterval(4444);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_ingot"))
        .key("challenge_unarmed_power_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond"))
            .key("challenge_unarmed_power_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_unarmed_power_500", "unarmed.power.unarmed-kills", 500, 400);
    registerMilestone("challenge_unarmed_power_5k", "unarmed.power.unarmed-kills", 5000, 1500);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    reconcile(player.player());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getUnarmedDamage(level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile adaptPlayer : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = adaptPlayer.player();
      withPlayerThread(player, () -> reconcile(player));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef p = e.player();
    reconcileWith(p, p.inventory().item(e.newSlot()), p.inventory().offHand());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    reconcileWith(e.player(), e.mainHand(), e.offHand());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    reconcile(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    reconcileNextTick(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPickupItemEvent e) {
    if (e.entity() instanceof PlayerRef p) {
      reconcileNextTick(p);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemBreakEvent e) {
    reconcileNextTick(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerRespawnEvent e) {
    reconcileNextTick(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    reconcile(e.player());
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }

    PlayerRef p = attack.attacker();
    ItemRef mainHand = p.inventory().mainHand();
    ItemRef offHand = p.inventory().offHand();
    if (!UnarmedHands.bare(p, mainHand, offHand)) {
      return;
    }
    double factor = getLevelPercent(attack.level());

    if (factor <= 0) {
      return;
    }
    reconcileWith(p, mainHand, offHand);
    xp(p, 0.321 * factor * UnarmedXp.credited(this, p, e.entity(), e.damage()), "unarmed-hit");
    if (factor >= 0.5) {
      float pitch = (float) (0.9D + (factor * 0.3D));
      cue(e.entity(), new FxCue(UnarmedDeclarations.cue("power_hit"), FxArgs.builder().number("pitch", pitch)
          .vector("direction", p.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
          (FxEmitter fallback) -> fallback
              .particle(Particles.CRIT, 3, 0, 1.0D, 0, 0.1D, 0.0D)
              .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.35F, pitch));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    LastDamage last = victim.lastDamage();
    if (last != null
        && last.damager() instanceof PlayerRef p
        && hasActiveAdaptation(p)
        && UnarmedHands.bare(p)) {
      addStat(p, "unarmed.power.unarmed-kills", 1);
      Loc contact = FxAnchors.contact(victim, p.location());
      Vec3 blow = victim.location().position().subtract(p.location().position());
      Vec3 level = new Vec3(blow.x(), 0D, blow.z());
      Vec3 along = level.lengthSquared() < 1.0E-6D ? Vec3.ZERO : level.normalize();
      double feet = victim.location().y() - contact.y();
      Fx.cue(this, contact, new FxCue(UnarmedDeclarations.cue("power_kill"), FxArgs.builder().vector("direction", blow)
              .build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
              .particle(Particles.CRIT, 4, 0D, 0D, 0D, 0.1D, 0.1D)
              .particle(Particles.CLOUD, 3, along.x() * 0.4D, feet + 0.05D, along.z() * 0.4D, 0.15D, 0.05D)
              .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.6F, 0.7F));
    }
  }

  private void reconcile(PlayerRef p) {
    if (p == null || !p.isOnline()) {
      return;
    }
    reconcileWith(p, p.inventory().mainHand(), p.inventory().offHand());
  }

  private void reconcileWith(PlayerRef p, ItemRef mainHand, ItemRef offHand) {
    if (p == null || !p.isOnline()) {
      return;
    }

    int level = getActiveLevel(p);
    double scalar = powerScalar(getLevelPercent(level), getConfig().damageFactor);
    boolean bareHanded = UnarmedHands.bare(p, mainHand, offHand);
    if (shouldApplyPower(level, bareHanded, scalar)) {
      AdaptAttributeService.get().applyTimed(p, getId().toString(), SLOT_POWER, Attributes.ATTACK_DAMAGE, scalar, AttributeOperation.ADD_MULTIPLIED_TOTAL, REFRESH_DURATION_TICKS);
      if (lit.put(p.uuid(), Boolean.TRUE) == null) {
        HudStatus.toggle(p.uuid(), this, true);
      }
    } else {
      AdaptAttributeService.get().remove(p, getId().toString(), SLOT_POWER, Attributes.ATTACK_DAMAGE);
      if (lit.remove(p.uuid()) != null) {
        HudStatus.clear(p.uuid(), this, HudGlyph.TOGGLE);
      }
    }
    if (shouldApplyPower(level, bareHanded, scalar) && masterworked(p)) {
      AdaptAttributeService.get().applyTimed(p, getId().toString(), SLOT_MASTERWORK_SPEED, Attributes.ATTACK_SPEED,
          getConfig().masterworkAttackSpeedBonus, AttributeOperation.ADD_MULTIPLIED_TOTAL, REFRESH_DURATION_TICKS);
    } else {
      AdaptAttributeService.get().remove(p, getId().toString(), SLOT_MASTERWORK_SPEED, Attributes.ATTACK_SPEED);
    }
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    reconcile(player);
  }

  private void reconcileNextTick(PlayerRef p) {
    AdaptApi.scheduler().runEntity(p, () -> reconcile(p), 1);
  }

  /** The damage Power adds to the player's bare fist; 0 without Power, with a tool in hand, or without a fist. */
  public double bonusDamage(PlayerRef player) {
    int level = getActiveLevel(player);
    double fist = player.attributeBase(Attributes.ATTACK_DAMAGE);
    if (level <= 0 || Double.isNaN(fist) || !UnarmedHands.bare(player)) {
      return 0D;
    }
    return fist * powerScalar(getLevelPercent(level), getConfig().damageFactor);
  }

  private double getUnarmedDamage(int level) {
    return powerScalar(getLevelPercent(level), getConfig().damageFactor);
  }

  static double powerScalar(double levelPercent, double damageFactor) {
    return levelPercent * damageFactor;
  }

  static boolean shouldApplyPower(int activeLevel, boolean bareHanded, double scalar) {
    return activeLevel > 0 && bareHanded && scalar != 0D;
  }


  @ConfigDescription("Improved base unarmed damage.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Damage Factor for the Unarmed Power adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageFactor = 2.57;
    @ConfigDoc(value = "Attack speed multiplier a masterworked player gains bare-handed; 0.25 recharges punches 25% faster.", impact = "Higher values let the stronger punch come out more often.")
    double masterworkAttackSpeedBonus = 0.25;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 7;
      initialCost = 2;
    }
  }
}
