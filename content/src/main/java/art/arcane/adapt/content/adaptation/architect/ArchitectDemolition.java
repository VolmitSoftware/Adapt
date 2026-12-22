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

package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;

public class ArchitectDemolition extends SimpleAdaptation<ArchitectDemolition.Config> {
  public static final Id ID = Id.adapt("architect/demolition");
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.architectdemolition.preferences.preference_sneak"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<Materials> MATERIALS = PlayerPreference.of("materials", Materials.class, Materials.ALL, List.of(
          new PlayerPreference.Choice<>(Materials.ALL, Text.key("adapt.architectdemolition.preferences.preference_materials_all"), Id.minecraft("stone"), 1),
          new PlayerPreference.Choice<>(Materials.WOOD, Text.key("adapt.architectdemolition.preferences.preference_materials_wood"), Id.minecraft("oak_planks"), 1),
          new PlayerPreference.Choice<>(Materials.STONE, Text.key("adapt.architectdemolition.preferences.preference_materials_stone"), Id.minecraft("stone_bricks"), 1),
          new PlayerPreference.Choice<>(Materials.GLASS, Text.key("adapt.architectdemolition.preferences.preference_materials_glass"), Id.minecraft("glass"), 1))).labelled(Text.key("adapt.architectdemolition.preferences.preference_materials"));

  private static final List<BiPredicate<PlayerRef, BlockRef>> NATURAL_ERASERS = new CopyOnWriteArrayList<>();
  private final Map<BlockKey, DemolitionMark> placed;
  private final Map<UUID, ConcurrentLinkedDeque<BlockKey>> order;
  private final Map<Long, PendingBreak> pendingBreaks = new ConcurrentHashMap<>();

  private static final Id AIR = Id.minecraft("air");
  private static final List<String> USE_COUNTERS = List.of("bites", "servings");

  public ArchitectDemolition() {
    super(ID);
    registerConfiguration(ArchitectDemolition.Config.class);
    setIcon(Id.minecraft("tnt"));
    setInterval(10880);
    placed = new ConcurrentHashMap<>();
    order = new ConcurrentHashMap<>();
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("tnt"))
        .key("challenge_architect_demolition_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("tnt"))
            .key("challenge_architect_demolition_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_architect_demolition_500", "architect.demolition.blocks-demolished", 500, 300);
    registerMilestone("challenge_architect_demolition_5k", "architect.demolition.blocks-demolished", 5000, 1000);
  }

  private boolean acceptsMaterial(PlayerRef player, Id material) {
    String name = material.path().toUpperCase(Locale.ROOT);
    return switch (preference(player, MATERIALS)) {
      case ALL -> true;
      case WOOD -> name.endsWith("_PLANKS") || name.endsWith("_LOG") || name.endsWith("_WOOD") || name.endsWith("_STEM") || name.endsWith("_HYPHAE");
      case STONE -> name.contains("STONE") || name.contains("BRICK") || name.contains("DEEPSLATE");
      case GLASS -> name.contains("GLASS");
    };
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SNEAK, MATERIALS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.architect.demolition.lore1").resolve());
    statLore(v, TextFormat.GREEN, "", getWindowMillis(getLevelPercent(level)) / 1000, 2);
  }




  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef p = e.player();
    forget(e.block());
    if (!p.gameMode().isSurvivalLike() || getActiveLevel(p) <= 0) {
      return;
    }

    ItemRef placedItem = snapshotPlacedItem(e.itemInHand(), e.block().state().placementItem());
    if (placedItem == null) {
      return;
    }

    UUID id = p.uuid();
    BlockKey block = BlockKey.of(e.block());
    ConcurrentLinkedDeque<BlockKey> deque = order.computeIfAbsent(id, unused -> new ConcurrentLinkedDeque<>());
    deque.addLast(block);
    placed.put(block, new DemolitionMark(id, System.currentTimeMillis(), placedItem, useCounters(e.block().state())));
    cue(e.block().location().add(0.5, 0.5, 0.5), FxCue.of(ArchitectDeclarations.Cues.DEMOLISH_TAG), FxPriority.AMBIENT,
        FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 2, 0.1D));
    int cap = trackingCap((int) (getConfig().maxTrackedPerPlayer * Mutations.strength(this, p)));
    while (deque.size() > cap) {
      BlockKey oldest = deque.pollFirst();
      if (oldest != null) {
        placed.remove(oldest);
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDamageEvent e) {
    BlockKey key = BlockKey.of(e.block());
    DemolitionMark mark = placed.isEmpty() ? null : placed.get(key);
    if (mark == null) {
      eraseNatural(e);
      return;
    }

    PlayerRef p = e.player();
    if (!stillPlaced(e.block(), mark)) {
      placed.remove(key, mark);
      return;
    }
    if (!mark.owner().equals(p.uuid()) || !acceptsMaterial(p, e.block().type())
        || (preferenceEnabled(p, SNEAK) && !p.isSneaking())) {
      return;
    }

    Adaptation.BlockActionContext context = resolveBlockBreakContext(p, e.block().location());
    if (context == null) {
      return;
    }

    if (System.currentTimeMillis() - mark.at() > getWindowMillis(getLevelPercent(context.level())) * Mutations.strength(this, p)) {
      placed.remove(key, mark);
      return;
    }

    e.setInstaBreak(true);
    fx(e.block().location().add(0.5, 0.5, 0.5), FxPriority.COMBAT, FxKind.AESTHETIC, p)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_HIT, 0.5f, 0.7f);
  }

  /**
   * Asked when an eraser click lands on a block that is not a fresh placement, before it is refused; a handler that
   * returns true takes the click. Only for players with Mason's Eraser.
   */
  public static void onEraseNatural(BiPredicate<PlayerRef, BlockRef> handler) {
    NATURAL_ERASERS.add(handler);
  }

  private void eraseNatural(BlockDamageEvent e) {
    if (NATURAL_ERASERS.isEmpty()) {
      return;
    }
    PlayerRef p = e.player();
    if (getActiveLevel(p) <= 0 || (preferenceEnabled(p, SNEAK) && !p.isSneaking())) {
      return;
    }
    for (BiPredicate<PlayerRef, BlockRef> handler : NATURAL_ERASERS) {
      if (handler.test(p, e.block())) {
        e.setCancelled(true);
        return;
      }
    }
  }

  /** Reserves the drop before other block recovery abilities run. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    if (placed.isEmpty()) {
      return;
    }

    DemolitionMark mark = placed.get(BlockKey.of(e.block()));
    if (mark == null || !e.dropItems() || !e.player().gameMode().isSurvivalLike() || !stillPlaced(e.block(), mark)) {
      return;
    }

    PlayerRef p = e.player();
    if (!mark.owner().equals(p.uuid()) || !acceptsMaterial(p, e.block().type())
        || (preferenceEnabled(p, SNEAK) && !p.isSneaking())) {
      return;
    }

    int level = getActiveBlockBreakLevel(p, e.block().location());
    if (level <= 0) {
      return;
    }

    if (System.currentTimeMillis() - mark.at() > getWindowMillis(getLevelPercent(level)) * Mutations.strength(this, p)) {
      return;
    }

    // Reserve the vanilla drop now. A protection handler at HIGHEST can still deny this break.
    pendingBreaks.put(e.dispatchId(), new PendingBreak(mark, level));
    e.setDropItems(false);
    e.setExperience(0);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void onErased(BlockBreakEvent e) {
    PendingBreak pending = pendingBreaks.remove(e.dispatchId());
    if (e.isCancelled() || e.dispatchCancelled()) {
      return;
    }
    if (pending == null) {
      forget(e.block());
      return;
    }
    DemolitionMark original = pending.mark();
    if (!placed.remove(BlockKey.of(e.block()), original) || e.dropItems() || !stillPlaced(e.block(), original)) {
      return;
    }

    PlayerRef p = e.player();
    // A grown block returns what growing it cost, never the block itself.
    GrownLedger.Build grown = GrownLedger.build(e.block());
    List<ItemRef> restitution = grown == null ? ArchitectScaffolder.collectRestitution(e.block(), original.placed())
        : grown.paid();
    if (grown != null) {
      GrownLedger.forget(e.block());
    } else if (restitution.isEmpty()) {
      // A container without readable contents must use its native drops, never the original filled item.
      e.setDropItems(true);
      return;
    }
    if (!restitution.isEmpty()) {
      restitute(p, e.block().center(), restitution);
    }
    Id demolished = e.block().type();
    cue(e.block().location().add(0.5, 0.5, 0.5), FxCue.of(ArchitectDeclarations.Cues.DEMOLISH_POP), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
      TradeLooks.burstRig(this, e.block().location().add(0.5D, 0.3D, 0.5D), demolished, 7, 14, FxKind.AESTHETIC, p);
      fallback.dustBurst(new Rgb(255, 120, 40), 3, 0.4D, 1.0F)
          .chord(Sounds.BLOCK_STONE_BREAK, 0.6f, 1.0f, Sounds.BLOCK_ANVIL_LAND, 0.15f, 1.6f);
    });

    addStat(p, "architect.demolition.blocks-demolished", 1);
    Mutations.landed(this, p);
    xp(p, getConfig().xpPerDemolish);
    if (!masterworked(p)) {
      return;
    }
    Chain chain = new Chain(demolished, (long) (getWindowMillis(getLevelPercent(pending.level()))
        * Mutations.strength(this, p)), SiteStores.wholeRow(this, p));
    UUID id = p.uuid();
    long now = System.currentTimeMillis();
    List<BlockRef> touching = ArchitectBuilds.connected(e.block(), chain.whole() ? siteStoresRowBlocks() : getConfig().masterworkChainBlocks,
        (BlockRef candidate) -> chained(candidate, id, chain, now) != null);
    for (BlockRef block : touching) {
      BlockKey key = BlockKey.of(block);
      DemolitionMark mark = chained(block, id, chain, now);
      if (mark == null || !canBlockBreak(p, block.location()) || !placed.remove(key, mark)) {
        continue;
      }
      if (!ProtectionProbes.attemptBlockBreakProbe(p, block)) {
        placed.putIfAbsent(key, mark);
        continue;
      }
      if (!stillPlaced(block, mark)) {
        continue;
      }
      block.setType(AIR, true);
      if (stillPlaced(block, mark)) {
        placed.putIfAbsent(key, mark);
        continue;
      }
      restitute(p, block.center(), List.of(mark.placed().copy()));
      cue(block.location().add(0.5, 0.5, 0.5), FxCue.of(ArchitectDeclarations.Cues.DEMOLISH_POP), FxPriority.AMBIENT,
          FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback.dustBurst(new Rgb(255, 120, 40), 2, 0.3D, 0.8F));
    }
  }

  /** Site Stores: the most placements one erase takes with it. */
  public int siteStoresRowBlocks() {
    return Math.max(getConfig().masterworkChainBlocks, getConfig().siteStoresRowBlocks);
  }

  /**
   * The player's mark on a plain block placed inside the chain's window, of the chain's type unless it takes the whole run, or null. A block holding
   * anything beyond its item, such as a container, is left for a direct erase.
   */
  private @Nullable DemolitionMark chained(BlockRef block, UUID owner, Chain chain, long now) {
    DemolitionMark mark = placed.get(BlockKey.of(block));
    if (mark == null || !mark.owner().equals(owner) || now - mark.at() > chain.windowMillis()
        || (!chain.whole() && !chain.type().equals(block.type())) || !stillPlaced(block, mark)) {
      return null;
    }
    return block.blockEntityData() == null && !block.hasData() && block.container() == null
        && block.blockInventory() == null && block.campfire().isEmpty() ? mark : null;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPistonEvent e) {
    forget(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockExplodeEvent e) {
    forget(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityExplodeEvent e) {
    forget(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityChangeBlockEvent e) {
    forget(e.block());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBurnEvent e) {
    forget(e.block());
  }

  private void forget(List<BlockRef> blocks) {
    if (placed.isEmpty()) {
      return;
    }
    for (BlockRef block : blocks) {
      placed.remove(BlockKey.of(block));
    }
  }

  private void forget(BlockRef block) {
    if (!placed.isEmpty()) {
      placed.remove(BlockKey.of(block));
    }
  }

  /** True while the block at the mark is still one its remembered item places, with none of it eaten. */
  private static boolean stillPlaced(BlockRef block, DemolitionMark mark) {
    ItemRef item = mark.placed();
    BlockStateRef state = block.state();
    return item != null && item.type().equals(state.placementItem()) && mark.uses().equals(useCounters(state));
  }

  /**
   * The properties of {@code state} that count what was eaten or served from it, such as a cake's bites. A refund
   * needs them as they were at placement, so a half-eaten block never pays back the whole item.
   */
  public static Map<String, String> useCounters(BlockStateRef state) {
    Map<String, String> properties = state.properties();
    Map<String, String> counters = new HashMap<>();
    for (String name : USE_COUNTERS) {
      String value = properties.get(name);
      if (value != null) {
        counters.put(name, value);
      }
    }
    return counters;
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    ConcurrentLinkedDeque<BlockKey> deque = order.remove(e.player().uuid());
    if (deque == null) {
      return;
    }

    for (BlockKey block : deque) {
      placed.remove(block);
    }
  }

  static void clearInventory(InventoryRef inventory) {
    for (int slot = 0; slot < inventory.size(); slot++) {
      inventory.clear(slot);
    }
  }

  private void restitute(PlayerRef p, Loc location, List<ItemRef> items) {
    WorldRef world = location.world();
    for (ItemRef item : items) {
      if (item == null || item.type().isAir() || item.amount() <= 0) {
        continue;
      }

      ArchitectFlyIns.toPlayer(item, location.add(0.5D, 0.5D, 0.5D), p);
      for (ItemRef overflow : p.inventory().addItem(item)) {
        if (world != null && overflow != null && !overflow.type().isAir()) {
          world.dropItemNaturally(location.position(), overflow);
        }
      }
    }
  }

  private long getWindowMillis(double factor) {
    return (long) Math.max(1000, (getConfig().minWindowSeconds + factor * (getConfig().maxWindowSeconds - getConfig().minWindowSeconds)) * 1000D);
  }

  static int trackingCap(int configuredCap) {
    return Math.max(0, configuredCap);
  }

  static ItemRef snapshotPlacedItem(ItemRef hand, Id placementMaterial) {
    if (hand == null || hand.type().isAir() || hand.amount() <= 0
        || !hand.type().equals(placementMaterial)) {
      return null;
    }

    return hand.copyWithAmount(1);
  }

  /**
   * Shulker boxes carry their contents inside the dropped item, so their
   * inventory must never be harvested separately.
   */
  public static boolean keepsContentsInItem(Id type) {
    return type != null && type.path().endsWith("shulker_box");
  }

  static List<ItemRef> restitution(ItemRef placedItem, List<ItemRef> contents) {
    List<ItemRef> items = new ArrayList<>();
    if (placedItem != null && !placedItem.type().isAir()) {
      items.add(placedItem);
    }

    if (contents == null) {
      return items;
    }

    for (ItemRef content : contents) {
      if (content == null || content.type().isAir() || content.amount() <= 0) {
        continue;
      }

      items.add(content.copy());
    }

    return items;
  }

  private record DemolitionMark(UUID owner, long at, ItemRef placed, Map<String, String> uses) {
  }

  private record PendingBreak(DemolitionMark mark, int level) {
  }

  private record Chain(Id type, long windowMillis, boolean whole) {
  }

  record BlockKey(UUID worldId, BlockPos pos) {
    static BlockKey of(BlockRef block) {
      return new BlockKey(block.world().uid(), block.pos());
    }
  }

  @ConfigDescription("Blocks you recently placed break near-instantly and hand the placed item plus any stored contents straight back to you.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "How many seconds a placement counts as recent at level 0 progression.", impact = "Higher values let low-level players instabreak older placements.")
    double minWindowSeconds = 10;
    @ConfigDoc(value = "How many seconds a placement counts as recent at maximum level progression.", impact = "Higher values let max-level players instabreak older placements.")
    double maxWindowSeconds = 60;
    @ConfigDoc(value = "Maximum number of recent placements tracked per player.", impact = "Higher values remember more placements at slightly more memory cost.")
    int maxTrackedPerPlayer = 64;
    @ConfigDoc(value = "Adaptation xp granted per demolished block.", impact = "Higher values speed up adaptation progression from demolition.")
    double xpPerDemolish = 1;
    @ConfigDoc(value = "Most touching fresh placements of the same block a masterworked erase takes with the one erased.", impact = "Higher values clear more at once.")
    int masterworkChainBlocks = 16;
    @ConfigDoc(value = "Site Stores Mastery: most touching fresh placements, of any block, an erase takes with the one erased.", impact = "Higher values clear longer runs at once.")
    int siteStoresRowBlocks = 64;

    public Config() {
      baseCost = 2;
      initialCost = 1;
      costFactor = 0.5;
    }
  }

  public enum Materials { ALL, WOOD, STONE, GLASS }
}
