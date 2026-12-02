package art.arcane.adapt.content.mutation.pairs.enchanting;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCurseCleansing;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstones;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Enchanting leading Pickaxe, second ability: a pickaxe that breaks can leave one of its enchantments as a book. */
public final class SalvagedEnchant extends PairAbility<SalvagedEnchant.Config> {
  public SalvagedEnchant(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  /**
   * Read as the last durability point goes, while the pickaxe is still whole: the stack the break event carries can
   * already be spent.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    ItemRef pickaxe = e.item();
    if (e.damage() <= 0 || pickaxe.maxDamage() <= 0 || pickaxe.damage() + e.damage() < pickaxe.maxDamage()
        || getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(pickaxe)) {
      return;
    }
    List<Map.Entry<Id, Integer>> enchants = salvageable(pickaxe);
    if (!enchants.isEmpty()) {
      fire(player, null, player.location(), false, new Breaking(enchants));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Breaking breaking = context(Breaking.class);
    if (breaking == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<Map.Entry<Id, Integer>> enchants = breaking.enchants();
    Map.Entry<Id, Integer> picked = enchants.get(ThreadLocalRandom.current().nextInt(enchants.size()));
    ItemRef book = EnchantingGrindstones.book(picked.getKey(), picked.getValue());
    if (book == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    player.world().dropItemNaturally(player.location().position(), book);
    EnchantingCues.play(this, player.location().add(0, 0.5D, 0), EnchantingDeclarations.CUE_SHARD_GATHER, FxArgs.EMPTY,
        FxPriority.TRANSITION, player, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 12, 0, 0.3D, 0, 0.4D, 0.05D)
            .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.8F, 1.2F));
    return Outcome.INSTANT;
  }

  private static List<Map.Entry<Id, Integer>> salvageable(ItemRef pickaxe) {
    List<Map.Entry<Id, Integer>> enchants = new ArrayList<>();
    for (Map.Entry<Id, Integer> entry : pickaxe.enchantments().entrySet()) {
      if (!EnchantingCurseCleansing.isCurse(entry.getKey())) {
        enchants.add(Map.entry(entry.getKey(), entry.getValue()));
      }
    }
    return enchants;
  }

  private record Breaking(List<Map.Entry<Id, Integer>> enchants) {
  }

  @ConfigDescription("A pickaxe that breaks can leave one of its enchantments as a book at your feet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a breaking pickaxe leaves a book, at levels 1, 2 and 3.", impact = "Higher values save enchantments more often.")
    double[] chanceByLevel = {1D / 3D, 0.5D, 1D};
  }
}
