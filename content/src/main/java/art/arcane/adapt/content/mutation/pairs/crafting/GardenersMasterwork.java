package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.content.adaptation.sword.SwordsMachete;

/**
 * Crafting leading Herbalism, first ability: a hoe you craft can roll Masterwork reach, and a reach hoe makes Harvest
 * and Replant take the 3 by 3 around the crop, or 5 by 5 from the top roll at level 3.
 */
public final class GardenersMasterwork extends PairAbility<GardenersMasterwork.Config> {
  private static final DataKey<Integer> REACH = DataKey.adapt("hoe_reach", DataCodecs.INT);
  private final HerbalismHarvest harvest = new HerbalismHarvest(this, HerbalismReplant.MATERIALS, (BlockRef crop) -> true,
      (PlayerRef player, boolean replanted) -> {
      });
  private final BatchRoll rolls = new BatchRoll(this::reach);

  public GardenersMasterwork(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_hoe"));
    requires(HerbalismReplant.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reachChanceByLevel, level), 0), 1);
    statLore(v, Format.pc(level >= 3 ? getConfig().topRollChance : 0D, 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    if (isHoe(e.currentItem()) && getActiveLevel(e.player()) > 0) {
      rolls.craft(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareItemCraftEvent e) {
    rolls.prepare(e);
  }

  private ItemRef reach(PlayerRef player, ItemRef hoe) {
    int level = getActiveLevel(player);
    if (level <= 0 || hoe.data().get(REACH) != null
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().reachChanceByLevel, level)) {
      return hoe;
    }
    int radius = level >= 3 && ThreadLocalRandom.current().nextDouble() < getConfig().topRollChance ? 2 : 1;
    ItemRef marked = hoe.copy();
    marked.data().set(REACH, radius);
    List<String> lore = new ArrayList<>(marked.lore());
    int width = (radius * 2) + 1;
    lore.add(TextFormat.AQUA + Text.key(getLocalizationKey() + ".name").resolve() + " " + TextFormat.GRAY + width + "x" + width);
    marked.setLore(lore);
    return marked;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef crop = e.clickedBlock();
    ItemRef hoe = player.inventory().mainHand();
    Integer radius = hoe.data().get(REACH);
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || crop == null || radius == null
        || !HerbalismHarvest.isMature(crop) || getActiveLevel(player) <= 0) {
      return;
    }
    if (!Parents.learned(player, HerbalismReplant.ID)) {
      return;
    }
    fire(player, null, crop.location(), Mutations.farmedHarvest(crop), crop);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef center = context(BlockRef.class);
    ItemRef hoe = use.player().inventory().mainHand();
    Integer radius = hoe.data().get(REACH);
    if (center == null || radius == null) {
      return Outcome.MISSED;
    }
    int ripe = 0;
    PlayerRef player = use.player();
    boolean staged = BreakWavePort.current().available();
    List<BlockRef> sweep = new ArrayList<>();
    for (int x = -radius; x <= radius; x++) {
      for (int z = -radius; z <= radius; z++) {
        BlockRef cell = center.relative(x, 0, z);
        if ((x != 0 || z != 0) && HerbalismHarvest.isMature(cell)) {
          ripe++;
          if (staged) {
            sweep.add(cell);
            continue;
          }
          AdaptApi.scheduler().runAt(cell.location(), () -> harvest.harvest(player, cell, hoe), 1 + ripe % 4);
        }
      }
    }
    if (!sweep.isEmpty() && !SwordsMachete.wave(player, sweep, (BlockRef cell) -> harvest.harvest(player, cell, hoe))) {
      for (BlockRef cell : sweep) {
        AdaptApi.scheduler().runAt(cell.location(), () -> harvest.harvest(player, cell, hoe), 1);
      }
    }
    return ripe > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean isHoe(ItemRef item) {
    return item != null && !item.isEmpty() && item.type().path().endsWith("_hoe");
  }

  @ConfigDescription("Hoes you craft can roll Masterwork reach, which widens Harvest and Replant around the crop you harvest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of crafted hoes that roll reach at levels 1, 2 and 3.", impact = "Higher values give more hoes the wider harvest.")
    double[] reachChanceByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of level 3 reach rolls that reach 5 by 5 instead of 3 by 3.", impact = "Higher values make the widest hoes more common.")
    double topRollChance = 0.25D;
  }
}
