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

package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public class EnchantingArcaneSiphon extends SimpleAdaptation<EnchantingArcaneSiphon.Config> {
  public static final Id ID = Id.adapt("enchanting/arcane_siphon");
  public static final PlayerPreference<CommonPreferences.Toggle> BOOKS = CommonPreferences.toggle("books", Text.key("adapt.enchanting.preferences.enchantingarcanesiphon.books"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> BONUS_XP = CommonPreferences.toggle("bonus-xp", Text.key("adapt.enchanting.preferences.enchantingarcanesiphon.bonus-xp"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> PLAYER_VICTIMS = CommonPreferences.toggle("player-victims", Text.key("adapt.enchanting.preferences.enchantingarcanesiphon.player-victims"), CommonPreferences.Toggle.ON);

  private static final Id AIR = Id.minecraft("air");
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");
  private static final List<EquipmentSlot> GEAR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET, EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND);

  public EnchantingArcaneSiphon() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("soul_lantern"));
    setInterval(2600);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("soul_lantern"))
        .key("challenge_enchanting_siphon_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("enchanted_book"))
            .key("challenge_enchanting_siphon_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_enchanting_siphon_25", "enchanting.arcane-siphon.books-siphoned", 25, 400);
    registerMilestone("challenge_enchanting_siphon_250", "enchanting.arcane-siphon.books-siphoned", 250, 1200);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, BOOKS, BONUS_XP, PLAYER_VICTIMS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getDropChance(level), 0), 1);
    statLore(v, getQualityBonus(level), 2);
  }

  static double siphonDropChance(double base, double factor, double max, double levelPercent) {
    return Math.min(max, base + (levelPercent * factor));
  }

  static int siphonQualityBonus(double factor, double levelPercent) {
    return (int) Math.floor(levelPercent * factor);
  }

  private double getDropChance(int level) {
    return siphonDropChance(getConfig().dropChanceBase, getConfig().dropChanceFactor, getConfig().maxDropChance, getLevelPercent(level));
  }

  private int getQualityBonus(int level) {
    return siphonQualityBonus(getConfig().qualityFactor, getLevelPercent(level));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    if (e.platformCancelled() || e.entity() instanceof PlayerRef) {
      return;
    }
    LivingRef victim = e.entity();
    PlayerRef killer = e.killer();
    if (killer == null || GolemKillCredit.isGolemKill(victim) || TamePets.isPetKill(e, killer)) {
      return;
    }
    int level = getActiveDamageLevel(killer, victim);
    if (!isEligibleVictim(false, level, getConfig().maxLevel)) {
      return;
    }
    siphon(e, killer, victim, level, collectGearEnchants(victim), List.of());
  }

  /**
   * Player victims run at MONITOR so keep-inventory and Soul Link are settled: only gear that really drops is siphoned,
   * and the siphoned enchant leaves that dropped stack.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    PlayerRef victim = e.player();
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || e.keepInventory() || killer == null || killer.uuid().equals(victim.uuid())
        || GolemKillCredit.isGolemKill(victim)) {
      return;
    }
    int level = getActiveDamageLevel(killer, victim);
    if (!isEligibleVictim(true, level, getConfig().maxLevel) || !preferenceEnabled(killer, PLAYER_VICTIMS)) {
      return;
    }
    List<ItemRef> dropped = droppedGear(victim, e.drops());
    Map<Id, Integer> enchants = new HashMap<>();
    for (ItemRef item : dropped) {
      mergeHighest(enchants, item.enchantments());
    }
    siphon(e, killer, victim, level, enchants, dropped);
  }

  /** The death drops that are the victim's equipped gear, leaving out Soul Linked items. */
  static List<ItemRef> droppedGear(LivingRef victim, List<ItemRef> drops) {
    List<ItemRef> gear = new ArrayList<>();
    for (EquipmentSlot slot : GEAR) {
      ItemRef worn = victim.equipment(slot);
      if (worn == null || worn.isEmpty() || worn.enchantments().isEmpty()) {
        continue;
      }
      for (ItemRef drop : drops) {
        if (!gear.contains(drop) && !drop.isEmpty() && !EnchantingSoulVault.linked(drop) && drop.isSimilar(worn)) {
          gear.add(drop);
          break;
        }
      }
    }
    return gear;
  }

  private void siphon(EntityDeathEvent e, PlayerRef killer, LivingRef victim, int level, Map<Id, Integer> gearEnchants,
                      List<ItemRef> consumed) {
    if (gearEnchants.isEmpty()) {
      return;
    }

    int enchantCount = gearEnchants.size();
    if (preferenceEnabled(killer, BONUS_XP)) {
      double bonus = getConfig().bonusXpPerEnchant * enchantCount;
      xp(killer, bonus);
      Soulwright.charge(this, killer, bonus);
    }

    Loc corpse = victim.location().add(0, 1.0D, 0);
    if (ThreadLocalRandom.current().nextDouble() > getDropChance(level) || !preferenceEnabled(killer, BOOKS)) {
      siphonCue(killer, corpse, enchantCount, false);
      return;
    }

    List<Map.Entry<Id, Integer>> entries = new ArrayList<>(gearEnchants.entrySet());
    Map.Entry<Id, Integer> picked = entries.get(ThreadLocalRandom.current().nextInt(entries.size()));
    ItemRef book = makeSiphonBook(picked, getQualityBonus(level));
    for (ItemRef item : consumed) {
      item.removeEnchantment(picked.getKey());
    }

    e.drops().add(book);
    addStat(killer, "enchanting.arcane-siphon.books-siphoned", 1);
    siphonCue(killer, corpse, enchantCount, true);
  }

  /** Glyphs lift off the corpse's gear and stream into the killer; a siphoned book forms from them in the air. */
  private void siphonCue(PlayerRef killer, Loc corpse, int enchantCount, boolean book) {
    FxArgs args = FxArgs.builder().integer("glyphs", Math.min(2 + enchantCount * 2, 16)).integer("book", book ? 8 : 0)
        .number("x", killer.location().x() - corpse.x()).number("y", killer.location().y() + 1.2D - corpse.y())
        .number("z", killer.location().z() - corpse.z()).build();
    EnchantingCues.play(this, corpse, EnchantingDeclarations.CUE_SIPHON, args, FxPriority.COMBAT, killer,
        (FxEmitter fallback) -> {
          if (book) {
            siphonFx(fallback, corpse, killer);
          }
        });
  }

  /**
   * How much of {@code e}'s dropped experience Arcane Siphon added. Its bonus goes to skill XP and Soulwright charge,
   * never to the orbs, so this is always 0 and a death's dropped experience is all base.
   */
  public static int bonusExp(EntityDeathEvent e) {
    return 0;
  }

  static boolean isEligibleVictim(boolean playerVictim, int activeLevel, int maxLevel) {
    return activeLevel > 0 && (!playerVictim || activeLevel >= Math.max(1, maxLevel));
  }

  public static Map<Id, Integer> collectGearEnchants(LivingRef entity) {
    Map<Id, Integer> enchants = new HashMap<>();
    if (entity == null) {
      return enchants;
    }

    for (EquipmentSlot slot : GEAR) {
      accumulate(enchants, entity.equipment(slot));
    }
    return enchants;
  }

  private static void accumulate(Map<Id, Integer> enchants, ItemRef item) {
    if (item == null || item.amount() <= 0 || item.isEmpty() || item.type().equals(AIR)) {
      return;
    }

    mergeHighest(enchants, item.enchantments());
  }

  static <T> void mergeHighest(Map<T, Integer> destination, Map<T, Integer> source) {
    for (Map.Entry<T, Integer> entry : source.entrySet()) {
      destination.merge(entry.getKey(), entry.getValue(), Math::max);
    }
  }

  private ItemRef makeSiphonBook(Map.Entry<Id, Integer> picked, int qualityBonus) {
    ItemRef book = AdaptApi.platform().host().items().create(ENCHANTED_BOOK);
    int level = Math.max(1, Math.min(picked.getValue() + qualityBonus, AdaptApi.platform().host().registries().enchantmentMaxLevel(picked.getKey())));
    book.setStoredEnchantment(picked.getKey(), level);
    return book;
  }

  private void siphonFx(FxEmitter fallback, Loc corpse, PlayerRef killer) {
    Looks.gatherRig(this, corpse, 0.6D, 1.4D, 10, fallback.color(), FxKind.AESTHETIC, killer);
    fallback
        .particle(Particles.CRIT, 4, 0, 0.4D, 0, 0.3D, 0.05D)
        .chord(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.3F, Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5F, 1.5F);
  }


  @ConfigDescription("Killing entities in enchanted gear grants bonus XP and can siphon a book of their enchantments; player victims require max level.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Drop Chance Base for the Enchanting Arcane Siphon adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double dropChanceBase = 0.12;
    @ConfigDoc(value = "Controls Drop Chance Factor for the Enchanting Arcane Siphon adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double dropChanceFactor = 0.4;
    @ConfigDoc(value = "Controls Max Drop Chance for the Enchanting Arcane Siphon adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxDropChance = 0.5;
    @ConfigDoc(value = "Controls Quality Factor for the Enchanting Arcane Siphon adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double qualityFactor = 2;
    @ConfigDoc(value = "Controls Bonus Xp Per Enchant for the Enchanting Arcane Siphon adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusXpPerEnchant = 12;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 5;
      initialCost = 1;
    }
  }
}
