package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.crafting.Workshop;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Crafting leading Architect, second ability: every Architect build that pays through {@link ArchitectSupplyPayment} and
 * runs short of a block draws it from the player's ender chest and the containers they may open around them, and blocks
 * a build gives back are sorted into the container they came from, then one that already holds that block, then the
 * inventory.
 */
public final class BillOfMaterials extends PairAbility<BillOfMaterials.Config> {
  private static final Id SOURCE = Id.adapt("crafting/bill_of_materials");
  private static final Id CHEST_OPEN = Id.minecraft("block.chest.open");
  private static final Id CHEST_CLOSE = Id.minecraft("block.chest.close");
  private static final String ENDER_KEY = "ender";

  private static volatile @Nullable BillOfMaterials active;

  private final Map<UUID, Scan> scans = playerState();
  private final Map<UUID, Map<Id, String>> origins = playerState();
  private final Map<UUID, Map<String, Long>> shown = playerState();
  private final Map<UUID, Map<Id, Integer>> held = playerState();

  public BillOfMaterials(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
  }

  @Override
  protected void onRuntimeActivated() {
    active = this;
    ArchitectSupplyPayment.addSource(SOURCE, this::source);
  }

  @Override
  public void unregister() {
    active = null;
    ArchitectSupplyPayment.removeSource(SOURCE);
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().maxContainers), 2);
  }

  /** How many of {@code type} the player's ender chest and reachable containers hold; 0 without the ability. */
  public static int stored(PlayerRef player, Id type) {
    BillOfMaterials ability = active;
    int level = ability == null ? 0 : ability.getActiveLevel(player);
    if (level <= 0) {
      return 0;
    }
    ItemRef unit = AdaptApi.platform().host().items().create(type, 1);
    int total = 0;
    for (Place place : ability.scan(player, level).places()) {
      InventoryRef inventory = inventory(player, place);
      for (int slot = 0; inventory != null && slot < inventory.size(); slot++) {
        ItemRef stack = inventory.item(slot);
        total += stack != null && !stack.isEmpty() && stack.isSimilar(unit) ? stack.amount() : 0;
      }
    }
    return total;
  }

  /** Takes up to {@code amount} of {@code type} out of the ender chest and containers; returns the stacks taken. */
  public static List<ItemRef> pull(PlayerRef player, Id type, int amount) {
    List<ItemRef> pulled = new ArrayList<>();
    BillOfMaterials ability = active;
    ItemRef unit = AdaptApi.platform().host().items().create(type, 1);
    for (int left = amount; ability != null && left > 0; left--) {
      ItemRef one = ability.draw(player, unit, null);
      if (one == null) {
        break;
      }
      pulled.add(one);
    }
    return pulled;
  }

  /** Sorts blocks a build gave back: where they were drawn from, then a container holding that block, then the inventory. */
  public static void sortBack(PlayerRef player, List<ItemRef> items) {
    BillOfMaterials ability = active;
    int level = ability == null ? 0 : ability.getActiveLevel(player);
    if (level <= 0) {
      BuildPayment.give(player, items);
      return;
    }
    ability.returnItems(player, level, items);
  }

  private @Nullable BuildPayment source(PlayerRef player, ItemRef unit) {
    return getActiveLevel(player) > 0 ? new Draw(player) : null;
  }

  private @Nullable ItemRef draw(PlayerRef player, ItemRef unit, @Nullable Map<ItemRef, Place> record) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return null;
    }
    for (Place place : scan(player, level).places()) {
      InventoryRef inventory = inventory(player, place);
      for (int slot = 0; inventory != null && slot < inventory.size(); slot++) {
        ItemRef stack = inventory.item(slot);
        if (stack == null || stack.isEmpty() || !stack.isSimilar(unit)) {
          continue;
        }
        ItemRef one = stack.copyWithAmount(1);
        if (stack.amount() <= 1) {
          inventory.clear(slot);
        } else {
          inventory.setItem(slot, stack.copyWithAmount(stack.amount() - 1));
        }
        origins.computeIfAbsent(player.uuid(), (UUID id) -> new HashMap<>()).put(one.type(), place.key());
        if (record != null) {
          record.put(one, place);
        }
        announce(player, place, false, one.type());
        return one;
      }
    }
    return null;
  }

  private void returnItems(PlayerRef player, int level, List<ItemRef> items) {
    Scan scan = scan(player, level);
    List<ItemRef> rest = new ArrayList<>();
    for (ItemRef item : items) {
      if (item == null || item.isEmpty()) {
        continue;
      }
      Map<Id, String> from = origins.get(player.uuid());
      String key = from == null ? null : from.get(item.type());
      List<ItemRef> left = List.of(item);
      for (Place place : scan.places()) {
        if (key != null && place.key().equals(key)) {
          left = stash(player, place, left);
        }
      }
      for (Place place : scan.places()) {
        if (!left.isEmpty() && place.at() != null && holds(player, place, item)) {
          left = stash(player, place, left);
        }
      }
      rest.addAll(left);
    }
    BuildPayment.give(player, rest);
  }

  private List<ItemRef> stash(PlayerRef player, Place place, List<ItemRef> items) {
    InventoryRef inventory = inventory(player, place);
    if (inventory == null) {
      return items;
    }
    List<ItemRef> over = new ArrayList<>();
    boolean moved = false;
    for (ItemRef item : items) {
      List<ItemRef> left = inventory.addItem(item);
      moved |= left.isEmpty() || left.getFirst().amount() < item.amount();
      over.addAll(left);
    }
    if (moved) {
      announce(player, place, true, items.getFirst().type());
    }
    return over;
  }

  private static boolean holds(PlayerRef player, Place place, ItemRef item) {
    InventoryRef inventory = inventory(player, place);
    for (int slot = 0; inventory != null && slot < inventory.size(); slot++) {
      ItemRef stack = inventory.item(slot);
      if (stack != null && !stack.isEmpty() && stack.isSimilar(item)) {
        return true;
      }
    }
    return false;
  }

  /** The container's live inventory, so a chest broken since the scan is never read from. */
  private static @Nullable InventoryRef inventory(PlayerRef player, Place place) {
    Loc at = place.at();
    if (at == null) {
      return player.enderChest();
    }
    return at.world().blockAt(at.blockX(), at.blockY(), at.blockZ()).container();
  }

  private Scan scan(PlayerRef player, int level) {
    long now = System.currentTimeMillis();
    Scan cached = scans.get(player.uuid());
    if (cached != null && cached.level() == level && now - cached.at() <= getConfig().scanMillis) {
      return cached;
    }
    List<Place> places = new ArrayList<>();
    if (getConfig().enderChest) {
      places.add(new Place(ENDER_KEY, null));
    }
    Set<String> viewed = viewedByOthers(player);
    int containers = 0;
    for (Workshop.Source source : Workshop.containers(player, byLevel(getConfig().radiusByLevel, level), this)) {
      Loc at = source.at();
      if (at == null || containers >= getConfig().maxContainers) {
        continue;
      }
      String key = key(at);
      if (!viewed.contains(key)) {
        places.add(new Place(key, at));
        containers++;
      }
    }
    Scan scan = new Scan(places, level, now);
    scans.put(player.uuid(), scan);
    return scan;
  }

  private static Set<String> viewedByOthers(PlayerRef player) {
    Set<String> viewed = new HashSet<>();
    for (PlayerRef other : AdaptApi.platform().host().onlinePlayers()) {
      Optional<BlockRef> open = other.openContainerBlock();
      if (!other.uuid().equals(player.uuid()) && open.isPresent()
          && open.get().world().name().equals(player.world().name())) {
        for (BlockRef half : open.get().containerHalves()) {
          viewed.add(key(half.center()));
        }
        viewed.add(key(open.get().center()));
      }
    }
    return viewed;
  }

  private static String key(Loc at) {
    return at.blockX() + ":" + at.blockY() + ":" + at.blockZ();
  }

  /** One cue per container every {@code cueGapMillis}, so a long build shows a stream and not a flood. */
  private void announce(PlayerRef player, Place place, boolean back, Id type) {
    Map<String, Long> last = shown.computeIfAbsent(player.uuid(), (UUID id) -> new HashMap<>());
    String slot = place.key() + (back ? ":back" : ":draw");
    long now = System.currentTimeMillis();
    Long before = last.get(slot);
    if (before != null && now - before < getConfig().cueGapMillis) {
      return;
    }
    last.put(slot, now);
    Loc chest = place.at() == null ? player.location().add(0D, 1D, 0D) : place.at();
    fire(player, null, chest, false, new Flight(chest, back, type));
  }

  @Override
  public Outcome run(BlockUse use) {
    Flight flight = context(Flight.class);
    if (flight == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc hands = player.location().add(0D, 1D, 0D);
    Loc from = flight.back() ? hands : flight.chest();
    Loc to = flight.back() ? flight.chest() : hands;
    cue(flight.chest(), new FxCue(CraftingPairCues.BILL_OF_MATERIALS, FxArgs.builder()
            .vector("from", from.position()).vector("to", to.position()).flag("back", flight.back()).id("block", flight.type()).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 4, 0D, 0.2D, 0D, 0.3D, 0.05D)
            .sound(flight.back() ? CHEST_CLOSE : CHEST_OPEN, 0.5F, 1.2F));
    return Outcome.QUIET;
  }

  /** Remembers what the player carried before a block break, for blocks an eraser then hands back. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (!erases(player, e.block())) {
      return;
    }
    held.put(player.uuid(), carried(player));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onErased(BlockBreakEvent e) {
    PlayerRef player = e.player();
    Map<Id, Integer> before = held.remove(player.uuid());
    if (before != null && !e.dropItems()) {
      AdaptApi.scheduler().runEntity(player, () -> settle(player, before), getConfig().settleTicks);
    }
  }

  private boolean erases(PlayerRef player, BlockRef block) {
    ArchitectDemolition eraser = ArchitectBuilds.find(ArchitectDemolition.ID, ArchitectDemolition.class);
    return getActiveLevel(player) > 0 && player.gameMode().isSurvivalLike() && XpProvenance.wasPlaced(block)
        && eraser != null && eraser.getActiveLevel(player) > 0;
  }

  /** Moves blocks the eraser put in the inventory since {@code before} into storage. */
  void settle(PlayerRef player, Map<Id, Integer> before) {
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isOnline()) {
      return;
    }
    List<ItemRef> moved = new ArrayList<>();
    for (Map.Entry<Id, Integer> now : carried(player).entrySet()) {
      int gained = now.getValue() - before.getOrDefault(now.getKey(), 0);
      ItemRef unit = AdaptApi.platform().host().items().create(now.getKey(), 1);
      int removed = gained > 0 ? player.inventory().removeSimilar(unit, gained) : 0;
      if (removed > 0) {
        moved.add(unit.copyWithAmount(removed));
      }
    }
    if (!moved.isEmpty()) {
      returnItems(player, level, moved);
    }
  }

  private static Map<Id, Integer> carried(PlayerRef player) {
    Map<Id, Integer> counts = new HashMap<>();
    for (ItemRef stack : player.inventory().contents()) {
      if (stack != null && !stack.isEmpty() && ArchitectBuilds.placedState(stack) != null) {
        counts.merge(stack.type(), stack.amount(), Integer::sum);
      }
    }
    return counts;
  }

  private record Place(String key, @Nullable Loc at) {
  }

  private record Scan(List<Place> places, int level, long at) {
  }

  private record Flight(Loc chest, boolean back, Id type) {
  }

  /** One take for a build: the stack it reserved comes back to the container it left if the block is refused. */
  private final class Draw implements BuildPayment {
    private final PlayerRef player;
    private final Map<ItemRef, Place> taken = new IdentityHashMap<>();

    private Draw(PlayerRef player) {
      this.player = player;
    }

    @Override
    public synchronized @Nullable ItemRef take(ItemRef unit) {
      return draw(player, unit, taken);
    }

    @Override
    public synchronized void giveBack(ItemRef item) {
      Place place = taken.remove(item);
      InventoryRef inventory = place == null ? null : inventory(player, place);
      List<ItemRef> left = inventory == null ? List.of(item) : inventory.addItem(item);
      if (!left.isEmpty()) {
        sortBack(player, left);
      }
    }
  }

  @ConfigDescription("Architect builds draw missing blocks from the ender chest and nearby containers, and erased blocks go back to storage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you containers are used from at levels 1, 2 and 3.", impact = "Higher values reach farther storage rooms.")
    double[] radiusByLevel = {16D, 32D, 48D};
    @ConfigDoc(value = "Most containers one scan uses, nearest first.", impact = "Higher values reach more chests but cost more per scan.")
    int maxContainers = 64;
    @ConfigDoc(value = "Whether the ender chest is drawn from before the containers.", impact = "Off keeps builds to the chests in range.")
    boolean enderChest = true;
    @ConfigDoc(value = "Milliseconds a list of containers in range is reused.", impact = "Higher values scan less often during a build.")
    long scanMillis = 1000L;
    @ConfigDoc(value = "Milliseconds between flight cues for the same container.", impact = "Higher values show fewer streams.")
    long cueGapMillis = 500L;
    @ConfigDoc(value = "Ticks after an erase before returned blocks are sorted into storage.", impact = "Higher values wait longer for the eraser to finish.")
    long settleTicks = 1L;
  }
}
