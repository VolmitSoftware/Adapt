package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSeedSower;
import art.arcane.adapt.content.adaptation.crafting.CraftingBackpacks;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/** Crafting leading Herbalism, third ability: when the seeds in your hand run out, sowing refills them from your backpacks. */
public final class SeedSatchel extends PairAbility<SeedSatchel.Config> {
  private static final Set<String> SEEDS = Set.of("wheat_seeds", "beetroot_seeds", "melon_seeds", "pumpkin_seeds",
      "torchflower_seeds", "pitcher_pod", "carrot", "potato", "nether_wart");
  private static final int STORAGE_SLOTS = 36;

  public SeedSatchel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat_seeds"));
    requires(HerbalismSeedSower.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().backpacksByLevel, level)), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().mainHand();
    if (e.hand() != Hand.MAIN_HAND || !e.action().isRightClick() || !SEEDS.contains(held.type().path())
        || getActiveLevel(player) <= 0 || !Parents.learned(player, HerbalismSeedSower.ID)) {
      return;
    }
    Id seed = held.type();
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.inventory().mainHand().isEmpty()) {
        fire(player, null, player.location(), false, seed);
      }
    }, 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    Id seed = context(Id.class);
    PlayerInventoryRef inventory = use.player().inventory();
    if (seed == null || !inventory.mainHand().isEmpty()) {
      return Outcome.MISSED;
    }
    int packs = 0;
    int wanted = AdaptApi.platform().host().items().maxStackSize(seed);
    int pulled = 0;
    for (int slot = 0; slot < STORAGE_SLOTS && packs < byLevel(getConfig().backpacksByLevel, use.level()) && pulled < wanted; slot++) {
      ItemRef pack = inventory.item(slot);
      if (pack == null || !BackpackItem.isBackpack(pack) || CraftingBackpacks.isOpen(pack)) {
        continue;
      }
      packs++;
      ItemRef[] contents = BackpackItem.readContents(pack);
      for (int index = 0; index < contents.length && pulled < wanted; index++) {
        ItemRef stored = contents[index];
        if (stored != null && !stored.isEmpty() && seed.equals(stored.type())) {
          int take = Math.min(stored.amount(), wanted - pulled);
          pulled += take;
          contents[index] = stored.amount() > take ? stored.copyWithAmount(stored.amount() - take) : null;
        }
      }
      ItemRef updated = pack.copy();
      BackpackItem.writeContents(updated, contents);
      inventory.setItem(slot, updated);
    }
    if (pulled <= 0) {
      return Outcome.MISSED;
    }
    ItemRef pulledSeeds = AdaptApi.platform().host().items().create(seed, pulled);
    FidelityKit.fly(pulledSeeds, use.player().location().add(0D, 1.2D, 0D).add(use.player().location().direction().multiply(-0.4D)),
        use.player());
    inventory.setMainHand(pulledSeeds);
    return Outcome.INSTANT;
  }

  @ConfigDescription("When the seeds in your hand run out, sowing pulls the same seeds from the backpacks you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Backpacks searched at levels 1, 2 and 3.", impact = "Higher values draw on more backpacks.")
    int[] backpacksByLevel = {1, 2, 3};
  }
}
