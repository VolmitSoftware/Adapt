package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.block.BrewingStartEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryDragEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Brewing, third ability: brewing stands you placed in a row, each within two blocks of the next,
 * brew together. When one stand starts a brew, every other stand of the row with bottles and an empty ingredient slot
 * gets a locked share of the ingredient and brews the same thing; only the source spends its ingredient and fuel.
 * A share can never be taken out: clicks, drags and hoppers on it are refused, and a broken or exploded stand loses it.
 * The share carries a mark, so one left in a stand after a crash is cleared the next time anyone opens the stand.
 */
public final class DistilleryRow extends PairAbility<DistilleryRow.Config> {
  private static final DataKey<Byte> SHARE = DataKey.adapt("distillery-row-share", DataCodecs.BYTE);
  private static final Id BREWING_STAND = Id.minecraft("brewing_stand");
  private static final Id DRAGON_BREATH = Id.minecraft("dragon_breath");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Set<String> POTIONS = Set.of("potion", "splash_potion", "lingering_potion");
  private static final int INGREDIENT_SLOT = 3;
  private static final long POLL_MILLIS = 500L;
  private final Map<BlockRef, UUID> watched = new ConcurrentHashMap<>();
  private final Set<BlockRef> brewing = ConcurrentHashMap.newKeySet();
  private final Map<BlockRef, Share> shares = new ConcurrentHashMap<>();

  public DistilleryRow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cauldron"));
    setInterval(POLL_MILLIS);
  }

  @Override
  public void unregister() {
    for (BlockRef block : List.copyOf(shares.keySet())) {
      block.brewingStand().ifPresent((BrewingStandRef stand) -> end(block, stand, false));
    }
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rowSizeByLevel, level), 1);
    statLore(v, byLevel(getConfig().rowSizeByLevel, level) * BrewingStandRef.BOTTLE_SLOTS, 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (!e.isCancelled() && BREWING_STAND.equals(e.block().type()) && getActiveLevel(e.player()) > 0) {
      watched.put(e.block(), e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    BlockRef block = e.holderBlock();
    if (e.kind() != InventoryKind.BREWING || block == null) {
      return;
    }
    if (!shares.containsKey(block)) {
      block.brewingStand().ifPresent(DistilleryRow::clearShare);
    }
    if (getActiveLevel(e.player()) > 0 && e.player().uuid().equals(owner(block))) {
      watched.put(block, e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BrewingStartEvent e) {
    started(e.block(), true);
  }

  /** The poll for platforms that post no brew start: a watched stand whose brew time left zero started a brew. */
  @Override
  public void onTick() {
    for (Map.Entry<BlockRef, UUID> entry : List.copyOf(watched.entrySet())) {
      BlockRef block = entry.getKey();
      if (!block.world().isChunkLoaded(block.x() >> 4, block.z() >> 4) || shares.containsKey(block)) {
        continue;
      }
      AdaptApi.scheduler().runAt(block.location(), () -> poll(block));
    }
  }

  private void poll(BlockRef block) {
    Optional<BrewingStandRef> stand = block.brewingStand();
    if (stand.isEmpty()) {
      watched.remove(block);
      brewing.remove(block);
      return;
    }
    if (stand.get().brewingTime() <= 0) {
      brewing.remove(block);
    } else if (!brewing.contains(block)) {
      started(block, false);
    }
  }

  /** A brew starts in {@code block}; {@code announced} when the platform said so, else the poll saw it. */
  private void started(BlockRef block, boolean announced) {
    if (shares.containsKey(block)) {
      return;
    }
    UUID owner = owner(block);
    PlayerRef player = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (player == null || !player.isOnline() || getActiveLevel(player) <= 0) {
      return;
    }
    watched.put(block, owner);
    if (brewing.add(block) || announced) {
      fire(player, null, block.center(), false, new Start(block));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Start start = context(Start.class);
    PlayerRef player = use.player();
    BrewingStandRef source = start == null ? null : start.block().brewingStand().orElse(null);
    if (source == null || source.ingredient().isEmpty()) {
      return Outcome.MISSED;
    }
    ItemRef ingredient = source.ingredient();
    List<BlockRef> row = row(player, start.block(), byLevel(getConfig().rowSizeByLevel, use.level()));
    List<BlockRef> joined = new ArrayList<>();
    joined.add(start.block());
    for (BlockRef block : row) {
      BrewingStandRef stand = block.brewingStand().orElse(null);
      if (stand != null && share(player, block, stand, start.block(), ingredient)) {
        joined.add(block);
      }
    }
    if (joined.size() < 2) {
      return Outcome.MISSED;
    }
    int[] age = new int[1];
    TaskHandle[] task = new TaskHandle[1];
    task[0] = AdaptApi.scheduler().repeatAt(start.block().location(), () -> watch(start.block(), joined, ++age[0], task), 1L, 1L);
    addStat(player, "architect.distillery-row.shared-brews", joined.size() - 1);
    FxArgs.Builder args = FxArgs.builder().integer("count", joined.size());
    for (int i = 0; i < joined.size(); i++) {
      args.vector("s" + i, joined.get(i).center().position());
    }
    cue(start.block().center(), new FxCue(ArchitectDeclarations.Cues.DISTILLERY_ROW, args.build()), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .burst(Particles.BUBBLE_POP, 6, 0.3D)
            .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.5F, 1.2F));
    return Outcome.QUIET;
  }

  /**
   * Gives {@code stand} a locked share of {@code ingredient} when it is idle, holds a potion, has an empty ingredient
   * slot and its owner may open it. Its fuel is topped to one charge so vanilla starts the brew without burning
   * powder, and set back once the brew starts.
   */
  private boolean share(PlayerRef player, BlockRef block, BrewingStandRef stand, BlockRef source, ItemRef ingredient) {
    if (shares.containsKey(block) || stand.brewingTime() > 0 || !stand.ingredient().isEmpty() || !bottled(stand)
        || !allows(ProtectionCheck.ACCESS_CHEST, player, block.center(), null)) {
      return false;
    }
    int fuel = stand.fuelLevel();
    ItemRef share = ingredient.copyWithAmount(1);
    share.data().set(SHARE, (byte) 1);
    stand.setFuelLevel(Math.max(1, fuel));
    stand.setIngredient(share);
    shares.put(block, new Share(source, ingredient.type(), fuel, new boolean[1]));
    return true;
  }

  /** Each tick: shared stands that started take the source's time and their fuel back; finished or stopped ones end. */
  private void watch(BlockRef source, List<BlockRef> row, int age, TaskHandle[] task) {
    boolean live = false;
    BrewingStandRef from = source.brewingStand().orElse(null);
    for (BlockRef block : row) {
      Share share = shares.get(block);
      if (share == null || !share.source().equals(source)) {
        continue;
      }
      BrewingStandRef stand = block.brewingStand().orElse(null);
      if (stand == null) {
        shares.remove(block);
        continue;
      }
      if (!share.running()[0]) {
        if (stand.brewingTime() > 0) {
          share.running()[0] = true;
          stand.setFuelLevel(share.fuel());
          if (from != null && from.brewingTime() > 0) {
            stand.setBrewingTime(from.brewingTime());
          }
          live = true;
        } else if (age > getConfig().startWindowTicks) {
          end(block, stand, false);
        } else {
          live = true;
        }
      } else if (stand.brewingTime() <= 0) {
        end(block, stand, !carriesShare(stand.ingredient()));
      } else {
        live = true;
      }
    }
    if (!live && task[0] != null) {
      task[0].cancel();
    }
  }

  /** Ends a stand's share: what is left of it goes, and a finished stand chimes. */
  private void end(BlockRef block, BrewingStandRef stand, boolean finished) {
    Share share = shares.remove(block);
    if (share == null) {
      return;
    }
    clearShare(stand);
    if (!share.running()[0]) {
      stand.setFuelLevel(share.fuel());
    }
    ItemRef left = stand.ingredient();
    if (finished && DRAGON_BREATH.equals(share.type()) && !left.isEmpty() && GLASS_BOTTLE.equals(left.type())) {
      stand.setIngredient(AdaptApi.platform().host().items().empty());
    }
    if (finished) {
      cue(block.center(), new FxCue(ArchitectDeclarations.Cues.DISTILLERY_ROW, FxArgs.builder().flag("done", true).build()),
          FxPriority.AMBIENT, FxKind.AESTHETIC, null, (FxEmitter fallback) -> fallback
              .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.6F));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.isCancelled() || !BREWING_STAND.equals(e.block().type())) {
      return;
    }
    gone(e.block());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockExplodeEvent e) {
    if (!e.isCancelled()) {
      exploded(e.blocks());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityExplodeEvent e) {
    if (!e.isCancelled()) {
      exploded(e.blocks());
    }
  }

  private void exploded(List<BlockRef> blocks) {
    for (BlockRef block : blocks) {
      if (BREWING_STAND.equals(block.type())) {
        gone(block);
      }
    }
  }

  /** A stand leaves the world: its share is wiped so it never drops; the rest of its row brews on. */
  private void gone(BlockRef block) {
    shares.remove(block);
    watched.remove(block);
    brewing.remove(block);
    block.brewingStand().ifPresent(DistilleryRow::clearShare);
  }

  /** No click may lift, swap, collect or stack onto a share. */
  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    if (e.isCancelled() || e.viewKind() != InventoryKind.BREWING || !shared(e.player().openContainerBlock())) {
      return;
    }
    boolean ingredientSlot = e.clickedKind() == InventoryKind.BREWING && e.slot() == INGREDIENT_SLOT;
    boolean moves = e.action() == InventoryAction.COLLECT_TO_CURSOR
        || (e.clickedKind() == InventoryKind.PLAYER && e.action() == InventoryAction.MOVE_TO_OTHER_INVENTORY);
    if (ingredientSlot || moves) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryDragEvent e) {
    if (!e.isCancelled() && e.viewKind() == InventoryKind.BREWING && e.rawSlots().contains(INGREDIENT_SLOT)
        && shared(e.player().openContainerBlock())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryMoveItemEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Share into = e.destinationBlock() == null ? null : shares.get(e.destinationBlock());
    if ((into != null && e.item().type().equals(into.type())) || carriesShare(e.item())) {
      e.setCancelled(true);
    }
  }

  private boolean shared(Optional<BlockRef> block) {
    return block.isPresent() && shares.containsKey(block.get());
  }

  /** The other stands of the owner's row through {@code source}: stands they placed, chained within the link gap. */
  private List<BlockRef> row(PlayerRef player, BlockRef source, int size) {
    List<BlockRef> found = new ArrayList<>();
    found.add(source);
    Deque<BlockRef> open = new ArrayDeque<>();
    open.add(source);
    int gap = getConfig().linkGap;
    while (!open.isEmpty() && found.size() < size) {
      BlockRef at = open.poll();
      for (int dy = -gap; dy <= gap && found.size() < size; dy++) {
        for (int dx = -gap; dx <= gap && found.size() < size; dx++) {
          for (int dz = -gap; dz <= gap && found.size() < size; dz++) {
            BlockRef next = at.world().blockAt(at.x() + dx, at.y() + dy, at.z() + dz);
            if (!at.world().isChunkLoaded(next.x() >> 4, next.z() >> 4) || found.contains(next)
                || !BREWING_STAND.equals(next.type()) || !player.uuid().equals(owner(next))) {
              continue;
            }
            found.add(next);
            open.add(next);
          }
        }
      }
    }
    found.remove(0);
    return found;
  }

  /** Who placed {@code block}: the stand owner Brewing keeps, else the placement mark. */
  private static @Nullable UUID owner(BlockRef block) {
    Optional<UUID> owner = BlockOwners.owner(block);
    if (owner.isPresent()) {
      return owner.get();
    }
    OwnedPlacements.Mark mark = OwnedPlacements.at(block);
    return mark == null ? null : mark.owner();
  }

  private static boolean bottled(BrewingStandRef stand) {
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      ItemRef bottle = stand.bottle(slot);
      if (!bottle.isEmpty() && Id.MINECRAFT.equals(bottle.type().namespace()) && POTIONS.contains(bottle.type().path())) {
        return true;
      }
    }
    return false;
  }

  private static boolean carriesShare(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && item.data().has(SHARE);
  }

  private static void clearShare(BrewingStandRef stand) {
    if (carriesShare(stand.ingredient())) {
      stand.setIngredient(AdaptApi.platform().host().items().empty());
    }
  }

  /** A brew starting in a stand. */
  private record Start(BlockRef block) {
  }

  /** A stand brewing a share: its source, the ingredient kind, its fuel before the share, and whether it started. */
  private record Share(BlockRef source, Id type, int fuel, boolean[] running) {
  }

  @ConfigDescription("Brewing stands you placed in a row brew together from one ingredient.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most stands in a row at levels 1, 2 and 3, the source included.", impact = "Higher values brew more bottles from one ingredient.")
    int[] rowSizeByLevel = {4, 6, 8};
    @ConfigDoc(value = "Most blocks between one stand of a row and the next.", impact = "Higher values let rows spread out.")
    int linkGap = 2;
    @ConfigDoc(value = "Ticks a shared stand gets to start brewing before its share is taken back.", impact = "Rarely needs changing.")
    int startWindowTicks = 3;
  }
}
