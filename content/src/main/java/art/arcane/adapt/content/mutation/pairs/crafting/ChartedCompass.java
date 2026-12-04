package art.arcane.adapt.content.mutation.pairs.crafting;

import java.util.Optional;
import art.arcane.adapt.api.world.MapPort;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.CompassPort;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryStructures;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * Crafting leading Discovery, first ability: crafting a compass points your compass at the nearest structure Sixth
 * Sense tracks: on a modded server the crafted compass itself, lodestone style, elsewhere the player's compass target.
 * Where maps can be made, an empty map you carry is also charted: it becomes a filled map centred on the structure.
 */
public final class ChartedCompass extends PairAbility<ChartedCompass.Config> {
  private static final Id COMPASS = Id.minecraft("compass");
  private static final Id EMPTY_MAP = Id.minecraft("map");

  public ChartedCompass(MutationSlot slot) {
    super(slot, Config.class, COMPASS);
    requires(DiscoverySixthSense.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (COMPASS.equals(e.currentItem().type()) && Refunds.takes(e) && getActiveLevel(player) > 0
        && Parents.learned(player, DiscoverySixthSense.ID)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc found = nearest(player.location(), (int) Math.ceil(byLevel(getConfig().blocksByLevel, use.level()) / 16D));
    if (found == null) {
      return Outcome.MISSED;
    }
    if (CompassPort.current().available()) {
      int scale = getConfig().mapScale;
      AdaptApi.scheduler().runEntity(player, () -> {
        chart(player, found);
        map(player, found, scale);
      }, 1L);
      return Outcome.INSTANT;
    }
    player.setCompassTarget(found);
    return Outcome.INSTANT;
  }

  /** Points the compass just crafted, on the cursor or in the inventory, at the structure and gives it the shimmer. */
  private static void chart(PlayerRef player, Loc found) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef cursor = inventory.cursor();
    if (fresh(cursor)) {
      point(cursor, found);
      inventory.setCursor(cursor);
      return;
    }
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (fresh(item)) {
        point(item, found);
        inventory.setItem(slot, item);
        return;
      }
    }
  }

  /** Turns one empty map the player carries into a filled map centred on the structure. */
  private static void map(PlayerRef player, Loc found, int scale) {
    MapPort port = MapPort.current();
    if (!port.available()) {
      return;
    }
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (item == null || item.isEmpty() || !EMPTY_MAP.equals(item.type())) {
        continue;
      }
      Optional<ItemRef> charted = port.create(player, found, scale);
      if (charted.isEmpty()) {
        return;
      }
      item.setAmount(item.amount() - 1);
      inventory.setItem(slot, item.amount() <= 0 ? AdaptApi.platform().host().items().empty() : item);
      for (ItemRef leftover : inventory.addItem(charted.get())) {
        player.world().dropItemNaturally(player.location().position(), leftover);
      }
      return;
    }
  }

  private static boolean fresh(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && COMPASS.equals(item.type()) && !ItemVariants.shows(item, ItemVariants.CHARTED_COMPASS);
  }

  private static void point(ItemRef compass, Loc found) {
    CompassPort.current().point(compass, found);
    ItemVariants.apply(compass, ItemVariants.CHARTED_COMPASS);
  }

  private @Nullable Loc nearest(Loc origin, int radiusChunks) {
    Loc best = null;
    int searched = 0;
    for (Id structure : DiscoveryStructures.SENSED) {
      if (searched++ >= getConfig().mostSearches) {
        break;
      }
      Loc found = origin.world().locateNearestStructure(origin, structure, radiusChunks, false);
      if (found != null && (best == null || found.distanceSquared(origin) < best.distanceSquared(origin))) {
        best = found;
      }
    }
    return best;
  }

  @ConfigDescription("A compass you craft points at the nearest structure Sixth Sense tracks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks searched for a structure at levels 1, 2 and 3.", impact = "Higher values find structures farther away and cost more to search.")
    double[] blocksByLevel = {500D, 1000D, 2000D};
    @ConfigDoc(value = "Structure kinds searched per craft, in Sixth Sense's order.", impact = "Higher values find more kinds and cost more.")
    int mostSearches = 4;
    @ConfigDoc(value = "Zoom of the map an empty map is charted into, 0 closest to 4 widest.", impact = "Higher values show more land around the structure.")
    int mapScale = 1;
  }
}
