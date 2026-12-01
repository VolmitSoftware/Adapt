package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.block.BlockGrowEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Herbalism, second ability: a Fortune book clicked onto a stack of seeds is used up, and the
 * crops grown from those seeds drop as if harvested with Fortune.
 */
public final class FortuneSeeds extends PairAbility<FortuneSeeds.Config> {
  private static final Id FORTUNE = Id.minecraft("fortune");
  private static final Set<Id> SEEDS = Set.of(Id.minecraft("wheat_seeds"), Id.minecraft("beetroot_seeds"),
      Id.minecraft("carrot"), Id.minecraft("potato"), Id.minecraft("melon_seeds"), Id.minecraft("pumpkin_seeds"),
      Id.minecraft("torchflower_seeds"), Id.minecraft("pitcher_pod"), Id.minecraft("nether_wart"));
  private static final Set<Id> FRUITS = Set.of(Id.minecraft("melon"), Id.minecraft("pumpkin"));
  private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST);
  private static final DataKey<Integer> SEEDED = DataKey.adapt("enchanting-fortune-seeds", DataCodecs.INT);

  public FortuneSeeds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat_seeds"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().fortuneByLevel, level), 1);
    statLore(v, byLevel(getConfig().seedsPerBookByLevel, level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !isSeedClick(e)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  private static boolean isSeedClick(InventoryClickEvent e) {
    return EnchantingPairKit.isBookClick(e) && SEEDS.contains(e.currentItem().type())
        && e.cursor().storedEnchantments().containsKey(FORTUNE);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    ItemRef placed = e.itemInHand();
    int fortune = placed == null ? 0 : placed.data().getOrDefault(SEEDED, 0);
    if (fortune > 0) {
      e.block().data().set(SEEDED, fortune);
    }
  }

  /** A melon or pumpkin grows beside its stem, so the stem's mark moves onto the fruit it grew. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockGrowEvent e) {
    Id fruit = e.newState().type();
    if (!FRUITS.contains(fruit)) {
      return;
    }
    for (BlockFace face : SIDES) {
      BlockRef stem = e.block().relative(face);
      int fortune = stem.data().getOrDefault(SEEDED, 0);
      if (fortune > 0 && stem.type().path().endsWith(fruit.path() + "_stem")) {
        stem.data().remove(SEEDED);
        e.block().data().set(SEEDED, fortune);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (player == null || !e.block().data().has(SEEDED) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmedHarvest(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryClickEvent click = context(InventoryClickEvent.class);
    if (click != null) {
      return seed(use, click);
    }
    BlockDropItemEvent drop = context(BlockDropItemEvent.class);
    return drop == null ? Outcome.MISSED : harvest(drop);
  }

  private Outcome seed(BlockUse use, InventoryClickEvent e) {
    ItemRef seeds = e.currentItem();
    int fortune = Math.min(byLevel(getConfig().fortuneByLevel, use.level()), Math.max(1, e.cursor().storedEnchantments().get(FORTUNE)));
    if (seeds.amount() > byLevel(getConfig().seedsPerBookByLevel, use.level()) || seeds.data().getOrDefault(SEEDED, 0) >= fortune) {
      return Outcome.MISSED;
    }
    ItemRef seeded = seeds.copy();
    seeded.data().set(SEEDED, fortune);
    seeded.setGlintOverride(true);
    e.setCancelled(true);
    e.setCurrentItem(seeded);
    e.setCursor(AdaptApi.platform().host().items().empty());
    fx(use.player().eyeLocation(), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player())
        .particle(Particles.HAPPY_VILLAGER, 8, 0, 0, 0, 0.4D, 0.02D)
        .sound(Sounds.ITEM_CROP_PLANT, 0.8F, 1.3F);
    return Outcome.INSTANT;
  }

  private Outcome harvest(BlockDropItemEvent e) {
    BlockRef crop = e.block();
    int fortune = crop.data().getOrDefault(SEEDED, 0);
    crop.data().remove(SEEDED);
    boolean added = false;
    for (ItemEntityRef drop : e.items()) {
      ItemRef item = drop.item();
      int extra = ThreadLocalRandom.current().nextInt(fortune + 1);
      if (item != null && extra > 0) {
        ItemRef more = item.copy();
        more.setAmount(Math.min(item.maxStackSize(), item.amount() + extra));
        drop.setItem(more);
        added = true;
      }
    }
    return added ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A Fortune book clicked onto seeds makes the crops they grow drop as if harvested with Fortune.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Highest Fortune the seeds carry at levels 1, 2 and 3.", impact = "Higher values give bigger harvests.")
    int[] fortuneByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most seeds one book covers at levels 1, 2 and 3.", impact = "Higher values cover bigger stacks.")
    int[] seedsPerBookByLevel = {16, 32, 64};
  }
}
