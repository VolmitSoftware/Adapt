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

package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class SwordsHeirloomEdge extends SimpleAdaptation<SwordsHeirloomEdge.Config> {
  public static final Id ID = Id.adapt("sword/heirloom_edge");
  private static final Rgb HEIRLOOM = Rgb.of(0xE8C46A);
  public static final DataKey<Byte> FLAG_KEY = DataKey.adapt("heirloom_edge", DataCodecs.BYTE);
  public static final DataKey<Integer> KILLS_KEY = DataKey.adapt("heirloom_edge_kills", DataCodecs.INT);
  public static final DataKey<Double> BONUS_KEY = DataKey.adapt("heirloom_edge_bonus", DataCodecs.DOUBLE);
  /** Masterwork: the species this blade has banked a first-kill bonus for. */
  private static final DataKey<List<String>> SPECIES_KEY = DataKey.adapt("heirloom_edge_species", DataCodecs.STRING_LIST);
  private static final DataKey<Double> PARTIAL_KEY = DataKey.adapt("heirloom_edge_partial", DataCodecs.DOUBLE);
  private static final DataKey<String> LORE_KEY = DataKey.adapt("heirloom_edge_lore", DataCodecs.STRING);
  private static final Id MODIFIER_KEY = Id.adapt("heirloom_edge_damage");

  public SwordsHeirloomEdge() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_sword"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_sword"))
        .key("challenge_swords_heirloom_10")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_sword"))
            .key("challenge_swords_heirloom_100")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_swords_heirloom_10", "swords.heirloom-edge.banks", 10, 400);
    registerMilestone("challenge_swords_heirloom_100", "swords.heirloom-edge.banks", 100, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SwordPreferences.SWORDS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getGrowthPerBank(level), 2), 1);
    statLore(v, getConfig().killsPerBank, 2);
    statLore(v, Format.f(getBonusCap(level), 1), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareAnvilEvent e) {
    PlayerRef p = e.player();
    if (p == null || getActiveLevel(p) <= 0) {
      return;
    }

    String rename = e.renameText();
    if (rename == null || rename.isBlank()) {
      return;
    }

    ItemRef result = e.result();
    if (result == null || !ItemKinds.isSword(result) || !preference(p, SwordPreferences.SWORDS).accepts(result.type())) {
      return;
    }

    DataHolder data = result.data();
    if (!data.has(FLAG_KEY)) {
      data.set(FLAG_KEY, (byte) 1);
      data.set(KILLS_KEY, 0);
      data.set(BONUS_KEY, 0D);
    }

    applyHeirloomModifier(result, data.getOrDefault(BONUS_KEY, 0D));
    applyHeirloomLore(result, data.getOrDefault(KILLS_KEY, 0), data.getOrDefault(BONUS_KEY, 0D), null);
    e.setResult(result);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef p = e.killer();
    if (p == null || GolemKillCredit.isGolemKill(e.entity())) {
      return;
    }

    Id species = e.entity().type();
    AdaptApi.scheduler().runEntity(p, () -> bankKill(p, species));
  }

  public void bankKill(PlayerRef p) {
    bankKill(p, null);
  }

  /** Banks one kill; when masterworked, the first kill of {@code species} on this blade banks a full step at once. */
  public void bankKill(PlayerRef p, @Nullable Id species) {
    bankKill(p, species, 1D);
  }

  /**
   * Banks {@code share} of a kill (0 to 1) on the held heirloom; shares add up across calls and every whole kill counts
   * as one. The masterwork first-kill step for {@code species} applies whatever the share.
   */
  public void bankKill(PlayerRef p, @Nullable Id species, double share) {
    if (!p.isOnline()) {
      return;
    }
    int level = getActiveLevel(p);
    ItemRef hand = p.inventory().mainHand();
    if (level <= 0 || !heirloom(p, hand)) {
      return;
    }
    bank(p, level, hand, species, share);
    p.inventory().setMainHand(hand);
  }

  /**
   * Counts a kill of {@code victim} toward {@code sword}'s Heirloom Edge under its own rules, wherever the sword is,
   * and rewrites its lore. The caller writes {@code sword} back to its slot. False without Heirloom Edge or when the
   * sword is no heirloom.
   */
  public static boolean creditKill(PlayerRef player, ItemRef sword, LivingRef victim) {
    SwordsHeirloomEdge edge = AdaptApi.content().adaptation(ID).filter(SwordsHeirloomEdge.class::isInstance)
        .map(SwordsHeirloomEdge.class::cast).orElse(null);
    if (edge == null) {
      return false;
    }
    int level = edge.getActiveLevel(player);
    if (level <= 0 || !edge.heirloom(player, sword)) {
      return false;
    }
    edge.bank(player, level, sword, victim.type(), 1D);
    return true;
  }

  private boolean heirloom(PlayerRef p, ItemRef sword) {
    return ItemKinds.isSword(sword) && preference(p, SwordPreferences.SWORDS).accepts(sword.type())
        && sword.data().has(FLAG_KEY);
  }

  private void bank(PlayerRef p, int level, ItemRef hand, @Nullable Id species, double share) {
    DataHolder data = hand.data();
    double partial = data.getOrDefault(PARTIAL_KEY, 0D) + Math.max(0D, Math.min(1D, share));
    int whole = (int) Math.floor(partial + 1.0E-9D);
    partial = Math.max(0D, partial - whole);
    if (partial > 1.0E-9D) {
      data.set(PARTIAL_KEY, partial);
    } else {
      data.remove(PARTIAL_KEY);
    }
    int perBank = Math.max(1, getConfig().killsPerBank);
    double cap = getBonusCap(level);
    int kills = data.getOrDefault(KILLS_KEY, 0) + whole;
    double bonus = data.getOrDefault(BONUS_KEY, 0D);
    boolean banked = false;
    List<String> seen = null;
    if (species != null && masterworked(p)) {
      List<String> known = data.getOrDefault(SPECIES_KEY, List.of());
      String name = species.toString();
      if (!known.contains(name)) {
        seen = new ArrayList<>(known);
        seen.add(name);
        data.set(SPECIES_KEY, seen);
        kills = Math.max(kills, perBank);
      }
    }

    if (kills >= perBank) {
      if (bonus < cap) {
        kills -= perBank;
        bonus = Math.min(cap, bonus + getGrowthPerBank(level));
        banked = true;
      } else {
        kills = perBank;
      }
    }

    data.set(KILLS_KEY, kills);
    data.set(BONUS_KEY, bonus);
    applyHeirloomModifier(hand, bonus);
    applyHeirloomLore(hand, kills, bonus, seen);

    if (banked) {
      addStat(p, "swords.heirloom-edge.banks", 1);
      xp(p, getConfig().xpPerBank);
      cue(p.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_HEIRLOOM,
          FxArgs.builder().integer("notches", Math.max(1, (int) Math.round(bonus / Math.max(1.0E-6D, getGrowthPerBank(level))))).build()), FxPriority.TRANSITION,
          FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
              .dustBurst(HEIRLOOM, 6, 0.3D, 1.0F)
              .burst(Particles.TOTEM, 4, 0.3D)
              .chord(Sounds.BLOCK_ANVIL_USE, 0.3F, 1.7F, Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5F, 1.3F));
    }
  }

  public static void applyHeirloomModifier(ItemRef item, double bonus) {
    if (bonus <= 0) {
      item.removeAttributeModifier(Attributes.ATTACK_DAMAGE, MODIFIER_KEY);
      return;
    }

    item.setAttributeModifier(Attributes.ATTACK_DAMAGE,
        new AttributeMod(MODIFIER_KEY, bonus, AttributeOperation.ADD_VALUE), EquipmentSlot.MAIN_HAND);
  }

  /** Rewrites the blade's heirloom component or lore line from the kills and bonus banked in its data. */
  public static void refreshLore(ItemRef item) {
    DataHolder data = item.data();
    applyHeirloomLore(item, data.getOrDefault(KILLS_KEY, 0), data.getOrDefault(BONUS_KEY, 0D), null);
  }

  /**
   * Writes the heirloom component, whose tooltip section and blade notches the client draws; where components are
   * not registered the blade gets its lore line as before. A null {@code seen} keeps the species already written.
   */
  private static void applyHeirloomLore(ItemRef item, int kills, double bonus, @Nullable List<String> seen) {
    List<String> species = seen != null ? seen : SwordsDeclarations.HEIRLOOM.read(item)
        .map(SwordsDeclarations.Heirloom::species).orElse(List.of());
    if (SwordsDeclarations.HEIRLOOM.write(item, new SwordsDeclarations.Heirloom(kills, bonus, species))) {
      notch(item, bonus);
      return;
    }
    SwordBladeLore.replace(item, LORE_KEY, Text.key("adapt.sword.heirloom_edge.name").resolve("en_US"),
        TextFormat.GOLD + Text.key("adapt.sword.heirloom_edge.name").resolve());
  }

  /** Cuts one to three notches into the blade as the banked bonus grows, unless another variant marks it. */
  private static void notch(ItemRef item, double bonus) {
    boolean plain = item.itemModel() == null;
    for (ItemVariants.Variant notches : ItemVariants.HEIRLOOM) {
      plain |= ItemVariants.shows(item, notches);
    }
    if (plain && bonus > 0D) {
      ItemVariants.apply(item, ItemVariants.HEIRLOOM.get(bonus >= 2.5D ? 2 : bonus >= 1D ? 1 : 0));
    }
  }

  /** The damage an heirloom has banked into this blade, 0 for any other item. */
  public static double bankedBonus(ItemRef item) {
    DataHolder data = item.data();
    return data.has(FLAG_KEY) ? data.getOrDefault(BONUS_KEY, 0D) : 0D;
  }

  public double getGrowthPerBank(int level) {
    return getConfig().growthBase + (getLevelPercent(level) * getConfig().growthFactor);
  }

  public double getBonusCap(int level) {
    return getConfig().capBase + (getLevelPercent(level) * getConfig().capFactor);
  }


  @ConfigDescription("Name a sword at an anvil to make it an heirloom that banks a tiny permanent damage bonus every few kills.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Growth Base for the Swords Heirloom Edge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double growthBase = 0.15;
    @ConfigDoc(value = "Controls Growth Factor for the Swords Heirloom Edge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double growthFactor = 0.6;
    @ConfigDoc(value = "Controls Cap Base for the Swords Heirloom Edge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double capBase = 1.0;
    @ConfigDoc(value = "Controls Cap Factor for the Swords Heirloom Edge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double capFactor = 4.0;
    @ConfigDoc(value = "Kills required to bank one growth step on the blade.", impact = "Lower values bank power faster; higher values require more kills per step.")
    int killsPerBank = 5;
    @ConfigDoc(value = "Controls Xp Per Bank for the Swords Heirloom Edge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerBank = 12;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 3;
    }
  }
}
