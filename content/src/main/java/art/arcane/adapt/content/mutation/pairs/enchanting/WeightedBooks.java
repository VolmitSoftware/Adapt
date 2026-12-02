package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/**
 * Enchanting leading Kinetics, first ability: Feather Falling and Knockback books clicked onto a mace become Density
 * and Wind Burst, level for level, reaching past the usual cap at higher levels.
 */
public final class WeightedBooks extends PairAbility<WeightedBooks.Config> {
  private static final Map<Id, Id> CONVERSIONS = Map.of(
      Id.minecraft("feather_falling"), Id.minecraft("density"),
      Id.minecraft("knockback"), Id.minecraft("wind_burst"));

  public WeightedBooks(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().pastCapByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !EnchantingPairKit.isBookClick(e) || !ItemKinds.isMace(e.currentItem())) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryClickEvent e = context(InventoryClickEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ItemRef mace = e.currentItem().copy();
    boolean converted = false;
    for (Map.Entry<Id, Integer> stored : e.cursor().storedEnchantments().entrySet()) {
      Id into = CONVERSIONS.get(stored.getKey());
      if (into == null) {
        continue;
      }
      int cap = AdaptApi.platform().host().registries().enchantmentMaxLevel(into) + byLevel(getConfig().pastCapByLevel, use.level());
      int level = Math.min(cap, Math.max(1, stored.getValue()));
      if (mace.enchantmentLevel(into) < level) {
        mace.setEnchantment(into, level);
        converted = true;
      }
    }
    if (!converted) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    e.setCurrentItem(mace);
    e.setCursor(AdaptApi.platform().host().items().empty());
    EnchantingCues.play(this, use.player().eyeLocation(), EnchantingDeclarations.CUE_MACE_WEIGHT, EnchantingCues.facing(use.player()), FxPriority.TRANSITION, use.player(),
        (FxEmitter fx) -> fx
            .particle(Particles.GUST, 1, 0, 0, 0, 0, 0)
            .sound(Sounds.BLOCK_ANVIL_USE, 0.6F, 1.4F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Feather Falling and Knockback books clicked onto a mace become Density and Wind Burst.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Levels past the usual cap a converted enchantment may reach at levels 1, 2 and 3.", impact = "Higher values allow heavier maces.")
    int[] pastCapByLevel = {0, 1, 2};
  }
}
