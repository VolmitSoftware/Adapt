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
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingBackpacks;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class UnarmedDisarm extends SimpleAdaptation<UnarmedDisarm.Config> {
  public static final Id ID = Id.adapt("unarmed/disarm");
  private static final Id SHIELD = Id.minecraft("shield");
  private static final List<EquipmentSlot> ARMOR_SLOTS = List.of(EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD);
  private final Map<UUID, Long> targetLockUntil = playerState();

  public UnarmedDisarm() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("stick"));
    setInterval(5125);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_ingot"))
        .key("challenge_unarmed_disarm_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond"))
            .key("challenge_unarmed_disarm_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_unarmed_disarm_100", "unarmed.disarm.disarms", 100, 400);
    registerMilestone("challenge_unarmed_disarm_1k", "unarmed.disarm.disarms", 1000, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, UnarmedPreferences.PLAYERS, UnarmedPreferences.ARMOR);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getChance(level), 0), 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration((double) getConfig().targetCooldownMillis, 1), 2);
    statLore(v, Format.pc(getConfig().mobArmorDropChance, 0), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }

    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }

    PlayerRef p = attack.attacker();
    if (ItemKinds.isTool(p.inventory().mainHand()) || ItemKinds.isTool(p.inventory().offHand())) {
      return;
    }

    if (!(attack.target() instanceof LivingRef victim)) {
      return;
    }

    boolean victimIsPlayer = victim instanceof PlayerRef;
    if (victimIsPlayer && (!getConfig().allowDisarmPlayers || !preferenceEnabled(p, UnarmedPreferences.PLAYERS))) {
      return;
    }

    long now = System.currentTimeMillis();
    Long lock = targetLockUntil.get(victim.uuid());
    if (lock != null && now < lock) {
      return;
    }

    if (!fullCombo(p) && ThreadLocalRandom.current().nextDouble() > getChance(attack.level())) {
      return;
    }

    if (Minions.isMinion(victim)) {
      return;
    }

    ItemRef empty = AdaptApi.platform().host().items().empty();
    ItemRef knocked = knockHeld(p, victim);

    ItemRef armor = null;
    if (!victimIsPlayer && preferenceEnabled(p, UnarmedPreferences.ARMOR) && ThreadLocalRandom.current().nextDouble() < getConfig().mobArmorDropChance) {
      armor = takeRandomArmorPiece(p, victim, empty);
    }

    if (knocked == null && armor == null) {
      return;
    }

    targetLockUntil.put(victim.uuid(), now + getConfig().targetCooldownMillis);

    playDisarm(p, victim, knocked, armor);
    if (UnarmedXp.pays(this, p, victim)) {
      xp(p, getConfig().xpPerDisarm, "disarm");
    }
    addStat(p, "unarmed.disarm.disarms", 1);
  }

  /** Wrestler: knocks the held item out of a mob {@code p} grabbed. */
  void disarmGrabbed(PlayerRef p, LivingRef victim) {
    if (Minions.isMinion(victim)) {
      return;
    }
    ItemRef knocked = knockHeld(p, victim);
    if (knocked != null) {
      playDisarm(p, victim, knocked, null);
    }
  }

  /**
   * Takes the victim's held item, landing it as an item at the victim's own drop chance; null when it holds nothing a
   * disarm may take.
   */
  private @Nullable ItemRef knockHeld(PlayerRef p, LivingRef victim) {
    EquipmentSlot heldSlot = heldSlot(victim);
    if (heldSlot == null || CraftingBackpacks.isOpen(victim.equipment(heldSlot))) {
      return null;
    }
    ItemRef knocked = victim.equipment(heldSlot).copy();
    victim.setEquipment(heldSlot, AdaptApi.platform().host().items().empty());
    if (dropsTaken(victim, heldSlot)) {
      ItemEntityRef dropped = victim.world().dropItemNaturally(victim.location().add(0, 0.4, 0).position(), knocked);
      dropped.setPickupDelay(getConfig().pickupDelayTicks);
      if (!UnarmedFx.flyTo(knocked, victim.eyeLocation(), dropped.location())) {
        spinTrail(dropped, p);
      }
    }
    return knocked;
  }

  /** A masterworked player whose Combo Chain sits at full stacks: the disarm skips its chance roll. */
  private boolean fullCombo(PlayerRef p) {
    if (!masterworked(p)) {
      return false;
    }
    UnarmedComboChain chain = UnarmedComboChain.learned(p);
    return chain != null && chain.full(p);
  }

  /**
   * The hand a disarm takes from: the main hand when it holds anything, else an off-hand shield; null for neither. Gear
   * the mob would never drop is never taken.
   */
  public static @Nullable EquipmentSlot heldSlot(LivingRef victim) {
    ItemRef main = victim.equipment(EquipmentSlot.MAIN_HAND);
    if (main != null && !main.type().isAir() && victim.equipmentDropChance(EquipmentSlot.MAIN_HAND) > 0F) {
      return EquipmentSlot.MAIN_HAND;
    }
    ItemRef off = victim.equipment(EquipmentSlot.OFF_HAND);
    return off != null && off.type().equals(SHIELD) && victim.equipmentDropChance(EquipmentSlot.OFF_HAND) > 0F
        ? EquipmentSlot.OFF_HAND : null;
  }

  /**
   * Whether gear taken from a slot lands as an item: the entity's own death drop chance, so a disarm never yields
   * more than killing the mob would. Players hold a chance of 1 and always drop.
   */
  public static boolean dropsTaken(LivingRef victim, EquipmentSlot slot) {
    return ThreadLocalRandom.current().nextFloat() < victim.equipmentDropChance(slot);
  }

  private void spinTrail(ItemEntityRef item, PlayerRef cause) {
    FxAttach spin = Fx.attach(this, item, FxCue.of(UnarmedDeclarations.cue("disarm_spin")), FxKind.AESTHETIC, cause);
    if (spin.active()) {
      AdaptApi.scheduler().runEntity(item, spin::end, 6L);
      return;
    }
    timeline(item, FxKind.AESTHETIC, cause)
        .duration(6)
        .priority(FxPriority.TRAIL)
        .frame((fx, tick, progress) -> fx.particle(Particles.WAX_ON, 1, 0, 0.1D, 0, 0.05D, 0.0D))
        .start();
  }

  private void playDisarm(PlayerRef cause, LivingRef victim, ItemRef knocked, ItemRef armor) {
    Loc head = victim.location().add(0, 1.1D, 0);
    boolean shield = knocked != null && knocked.type().equals(SHIELD);
    FxArgs args = FxArgs.builder().vector("direction", victim.location().position().subtract(cause.location().position()))
        .flag("shield", shield).flag("armor", armor != null).build();
    cue(head, new FxCue(UnarmedDeclarations.cue("disarm"), args), FxPriority.COMBAT, FxKind.AESTHETIC, cause,
        (FxEmitter fx) -> {
          fx.particle(Particles.CRIT, 6, 0, 0, 0, 0.3D, 0.08D)
              .chord(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.8F, 1.35F, Sounds.ITEM_LEAD_BREAK, 0.9F, 0.8F);
          ItemRef sprayItem = knocked != null ? knocked : armor;
          if (sprayItem != null) {
            fx.particle(Particles.itemCrack(sprayItem), 8, 0, 0, 0, 0.15D, 0.05D);
          }
          if (shield) {
            fx.sound(Sounds.ITEM_SHIELD_BREAK, 0.4F, 1.4F);
          }
          if (armor != null) {
            fx.sound(Sounds.ITEM_ARMOR_EQUIP_IRON, 0.6F, 0.7F);
          }
        });
  }

  private double getChance(int level) {
    return Math.min(1, getConfig().chanceBase + (getLevelPercent(level) * getConfig().chanceFactor));
  }

  /** Takes a random worn piece, landing it as an item at the mob's own drop chance as {@link #knockHeld} does. */
  private ItemRef takeRandomArmorPiece(PlayerRef p, LivingRef victim, ItemRef empty) {
    int worn = 0;
    for (EquipmentSlot slot : ARMOR_SLOTS) {
      if (droppable(victim, slot)) {
        worn++;
      }
    }

    if (worn == 0) {
      return null;
    }

    int pick = ThreadLocalRandom.current().nextInt(worn);
    for (EquipmentSlot slot : ARMOR_SLOTS) {
      if (!droppable(victim, slot)) {
        continue;
      }

      if (pick == 0) {
        ItemRef taken = victim.equipment(slot).copy();
        victim.setEquipment(slot, empty);
        if (dropsTaken(victim, slot)) {
          ItemEntityRef dropped = victim.world().dropItemNaturally(victim.location().add(0, 0.4, 0).position(), taken);
          dropped.setPickupDelay(getConfig().pickupDelayTicks);
          if (!UnarmedFx.flyTo(taken, victim.location().add(0, 1.0D, 0), dropped.location())) {
            spinTrail(dropped, p);
          }
        }
        return taken;
      }
      pick--;
    }

    return null;
  }

  /** Gear in the slot that the mob would drop on death; drop chance 0 marks gear that must never become an item. */
  public static boolean droppable(LivingRef victim, EquipmentSlot slot) {
    return ItemKinds.isItem(victim.equipment(slot)) && victim.equipmentDropChance(slot) > 0F;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    targetLockUntil.values().removeIf(until -> until <= now);
  }

  @ConfigDescription("Bare-hand hits can knock the target's held item to the ground.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Allows disarming other players, not just mobs.", impact = "True lets bare-hand hits knock items out of player hands in PVP.")
    boolean allowDisarmPlayers = true;
    @ConfigDoc(value = "Chance that a successful disarm against a mob also knocks loose a worn armor piece.", impact = "Higher values strip mob armor faster; players never lose armor.")
    double mobArmorDropChance = 0.5;
    @ConfigDoc(value = "Base chance for a bare-hand hit to disarm the target.", impact = "Higher values make disarms proc more often at level 1.")
    double chanceBase = 0.04;
    @ConfigDoc(value = "Additional disarm chance granted at max level.", impact = "Higher values make disarms proc more often as levels increase.")
    double chanceFactor = 0.18;
    @ConfigDoc(value = "Pickup delay ticks applied to the knocked item.", impact = "Higher values keep the victim from re-grabbing the item for longer.")
    int pickupDelayTicks = 60;
    @ConfigDoc(value = "Per-target cooldown in milliseconds between disarms.", impact = "Higher values prevent chain-disarming the same target.")
    long targetCooldownMillis = 8000;
    @ConfigDoc(value = "XP granted per successful disarm.", impact = "Higher values speed up unarmed skill progression from disarms.")
    double xpPerDisarm = 28;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
