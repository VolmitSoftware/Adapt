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

package art.arcane.adapt.content.adaptation.crafting;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;

import org.jetbrains.annotations.Nullable;

public class CraftingTinkerer extends SimpleAdaptation<CraftingTinkerer.Config> {
  public static final Id ID = Id.adapt("crafting/tinkerer");

  public CraftingTinkerer() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("anvil"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_pickaxe"))
        .key("challenge_crafting_tinkerer_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond_pickaxe"))
            .key("challenge_crafting_tinkerer_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_crafting_tinkerer_50", "crafting.tinkerer.tools-tinkered", 50, 400);
    registerMilestone("challenge_crafting_tinkerer_500", "crafting.tinkerer.tools-tinkered", 500, 1500);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + "+ " + TextFormat.GRAY + Text.key("adapt.crafting.tinkerer.lore1").resolve());
    statLore(v, Format.pc(getPreserveChance(level), 0), 2);
    v.addLore(TextFormat.YELLOW + "~ " + TextFormat.GRAY + Text.key("adapt.crafting.tinkerer.lore3").resolve());
  }

  static double preserveChance(double base, double factor, double levelPercent) {
    return Math.min(1.0, base + (levelPercent * factor));
  }

  private double getPreserveChance(int level) {
    return preserveChance(getConfig().preserveChanceBase, getConfig().preserveChanceFactor, getLevelPercent(level));
  }


  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    PlayerRef p = e.player();
    ItemRef result = e.result();
    int level = getActiveLevel(p);
    if (level <= 0 || result == null || result.isEmpty() || result.type().isAir()) {
      return;
    }
    ItemRef preview = tinker(p, e.matrix(), result, true);
    if (preview != null) {
      e.setResult(preview);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    PlayerRef p = e.player();
    if (e.action() == InventoryAction.NOTHING || e.action() == InventoryAction.CLONE_STACK) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    ItemRef result = e.currentItem();
    if (result == null || result.isEmpty() || result.type().isAir()) {
      return;
    }

    boolean lossless = level >= getMaxLevel() || ThreadLocalRandom.current().nextDouble() <= getPreserveChance(level);
    ItemRef tinkered = tinker(p, e.matrix(), result, lossless);
    if (tinkered == null) {
      return;
    }
    e.setCurrentItem(tinkered);
    if (tinkered.enchantments().isEmpty() && CraftingMasterwork.bonus(tinkered) == null) {
      return;
    }

    addStat(p, "crafting.tinkerer.tools-tinkered", 1);
    Mutations.landed(this, p);
    cue(p.location().add(0, 1, 0), new FxCue(CraftingPairCues.TINKER_GLYPHS, FxArgs.builder()
            .vector("direction", p.location().direction()).number("pitch", lossless ? 1.6D : 1.0D).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter emitter) -> emitter
        .particle(Particles.ENCHANT, 12, 0, 0.3D, 0, 0.4D, 0.4D)
        .burst(Particles.CRIT, 6, 0.2D)
        .chord(Sounds.BLOCK_ANVIL_USE, 0.5F, 1.1F, Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.5F, lossless ? 1.6F : 1.0F));
  }

  /**
   * The repaired {@code result} carrying the inputs' merged enchantments and, with Masterwork's perk, the better kept
   * bonus; one merged enchantment is dropped unless {@code lossless}. Enchantments a shown preview put on
   * {@code result} that the merge does not keep are removed. Null when the grid is not a Tinkerer repair.
   */
  private @Nullable ItemRef tinker(PlayerRef p, List<ItemRef> matrix, ItemRef result, boolean lossless) {
    List<ItemRef> inputs = repairInputs(matrix, result.type());
    if (inputs == null) {
      return null;
    }

    Map<Id, Integer> merged = mergeEnchants(inputs);
    CraftingMasterwork masterwork = masterworked(p) ? Forging.masterwork() : null;
    CraftingMasterwork.Bonus kept = masterwork == null ? null
        : better(CraftingMasterwork.bonus(inputs.get(0)), CraftingMasterwork.bonus(inputs.get(1)));
    if (merged.isEmpty() && kept == null) {
      return null;
    }
    if (!lossless && !merged.isEmpty()) {
      dropRandomEnchant(merged);
    }

    ItemRef tinkered = result.copy();
    for (Id shown : List.copyOf(tinkered.enchantments().keySet())) {
      if (!merged.containsKey(shown)) {
        tinkered.removeEnchantment(shown);
      }
    }
    for (Map.Entry<Id, Integer> entry : merged.entrySet()) {
      tinkered.setEnchantment(entry.getKey(), entry.getValue());
    }
    if (kept != null) {
      ItemRef bonded = masterwork.apply(tinkered, kept);
      if (bonded != null) {
        tinkered = bonded;
      }
    }
    return tinkered;
  }

  /** Masterwork: the one bonus a combined tool keeps; the Edge outranks durability, never both bonuses together. */
  static CraftingMasterwork.@Nullable Bonus better(CraftingMasterwork.@Nullable Bonus first,
                                                   CraftingMasterwork.@Nullable Bonus second) {
    if (first == null || second == null) {
      return first == null ? second : first;
    }
    if (first.edge() != second.edge()) {
      return first.edge() ? first : second;
    }
    return first.durabilityShare() >= second.durabilityShare() ? first : second;
  }

  private List<ItemRef> repairInputs(List<ItemRef> matrix, Id resultType) {
    List<ItemRef> inputs = new ArrayList<>(2);
    for (ItemRef item : matrix) {
      if (item == null || item.isEmpty() || item.type().isAir()) {
        continue;
      }
      if (!item.type().equals(resultType)) {
        return null;
      }
      inputs.add(item);
      if (inputs.size() > 2) {
        return null;
      }
    }
    return inputs.size() == 2 ? inputs : null;
  }

  static Map<Id, Integer> mergeEnchants(List<ItemRef> inputs) {
    Map<Id, Integer> merged = new LinkedHashMap<>();
    for (ItemRef input : inputs) {
      mergeEnchants(merged, input.enchantments(), AdaptApi.platform().host().items()::enchantmentsConflict);
    }
    return merged;
  }

  /** Keeps the higher level of a shared enchantment and drops an incoming one that conflicts with one already kept. */
  static <T> Map<T, Integer> mergeEnchants(Map<T, Integer> merged, Map<T, Integer> incoming, BiPredicate<T, T> conflict) {
    for (Map.Entry<T, Integer> entry : incoming.entrySet()) {
      T enchantment = entry.getKey();
      if (merged.containsKey(enchantment)) {
        merged.merge(enchantment, entry.getValue(), Math::max);
      } else if (merged.keySet().stream().noneMatch((T kept) -> conflict.test(kept, enchantment))) {
        merged.put(enchantment, entry.getValue());
      }
    }
    return merged;
  }

  private void dropRandomEnchant(Map<Id, Integer> merged) {
    int target = ThreadLocalRandom.current().nextInt(merged.size());
    int index = 0;
    Id chosen = null;
    for (Id enchantment : merged.keySet()) {
      if (index == target) {
        chosen = enchantment;
        break;
      }
      index++;
    }
    if (chosen != null) {
      merged.remove(chosen);
    }
  }

  @ConfigDescription("Combine two damaged tools of the same type in the grid to keep their best enchantments instead of stripping them.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Chance to preserve every enchantment at level 1.", impact = "Higher values keep the full enchantment set more often at low levels.")
    double preserveChanceBase = 0.4;
    @ConfigDoc(value = "Additional preservation chance gained across levels.", impact = "Higher values reach lossless preservation sooner.")
    double preserveChanceFactor = 0.6;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }
}
