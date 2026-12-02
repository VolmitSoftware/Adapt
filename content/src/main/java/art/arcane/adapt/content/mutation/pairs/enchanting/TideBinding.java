package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Enchanting leading Seaborne, third ability: under water, Infusion Transfer may put Riptide and Loyalty on the same
 * trident, or from the second level Riptide and Channeling, for a few more levels.
 */
public final class TideBinding extends PairAbility<TideBinding.Config> {
  private static final Id RIPTIDE = Id.minecraft("riptide");
  private static final Id LOYALTY = Id.minecraft("loyalty");
  private static final Id CHANNELING = Id.minecraft("channeling");

  public TideBinding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().levelCost + byLevel(getConfig().extraCostByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (e.rawSlot() != 0 || e.click() != ClickKind.RIGHT || e.viewKind() != InventoryKind.ANVIL || !player.isInWater()
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryClickEvent e = context(InventoryClickEvent.class);
    PlayerRef player = use.player();
    InventoryRef top = player.openMenuInventory();
    if (e == null || top == null) {
      return Outcome.MISSED;
    }
    ItemRef base = top.item(0);
    ItemRef source = top.item(1);
    Id transfer = ItemKinds.isTrident(base) && ItemKinds.isItem(source) ? pairable(base, source, use.level()) : null;
    int cost = getConfig().levelCost + byLevel(getConfig().extraCostByLevel, use.level());
    if (transfer == null || player.level() < cost) {
      return Outcome.MISSED;
    }
    ItemRef bound = base.copy();
    bound.setEnchantment(transfer, EnchantingBooks.transferLevel(source, transfer));
    top.setItem(0, bound);
    top.setItem(1, EnchantingBooks.reduceSource(source, transfer));
    player.setLevel(player.level() - cost);
    e.setCancelled(true);
    AdaptApi.scheduler().runEntity(player, player::updateInventory, 1L);
    EnchantingCues.play(this, EnchantingCues.menuTop(player), EnchantingDeclarations.CUE_INFUSION,
        FxArgs.builder().id("p", AdaptParticles.BUBBLE_STREAM.type()).integer("kept", 4).build(), FxPriority.TRANSITION,
        player, (FxEmitter ignored) -> fx(player.eyeLocation(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
            .particle(Particles.BUBBLE, 12, 0, 0, 0, 0.5D, 0.05D)
            .sound(Sounds.ITEM_TRIDENT_THUNDER, 0.6F, 1.4F));
    return Outcome.INSTANT;
  }

  /** The tide enchantment on the source the base lacks and may take only through this ability, or null. */
  private @Nullable Id pairable(ItemRef base, ItemRef source, int level) {
    Map<Id, Integer> present = base.enchantments();
    for (Id enchant : EnchantingBooks.readEnchants(source).keySet()) {
      if (present.containsKey(enchant)) {
        continue;
      }
      boolean riptideLoyalty = (enchant.equals(RIPTIDE) && present.containsKey(LOYALTY)) || (enchant.equals(LOYALTY) && present.containsKey(RIPTIDE));
      boolean riptideChanneling = level >= getConfig().channelingLevel
          && ((enchant.equals(RIPTIDE) && present.containsKey(CHANNELING)) || (enchant.equals(CHANNELING) && present.containsKey(RIPTIDE)));
      if (riptideLoyalty || riptideChanneling) {
        return enchant;
      }
    }
    return null;
  }

  @ConfigDescription("Under water, Infusion Transfer can join Riptide with Loyalty or Channeling on one trident.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Levels a tide pairing always costs.", impact = "Higher values make pairings dearer.")
    int levelCost = 5;
    @ConfigDoc(value = "Extra levels on top of the base cost at levels 1, 2 and 3.", impact = "Higher values make pairings dearer.")
    int[] extraCostByLevel = {2, 1, 0};
    @ConfigDoc(value = "Level from which Riptide and Channeling may pair.", impact = "Lower values allow it sooner.")
    int channelingLevel = 2;
  }
}
