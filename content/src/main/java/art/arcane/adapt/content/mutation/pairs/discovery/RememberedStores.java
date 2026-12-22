package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.crafting.Workshop;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.golem.node.NodeRules;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.PlayerRecipeBookClickEvent;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Discovery leading Crafting, first ability: every container you have opened is remembered, and a recipe book click
 * pulls what the grid lacks out of the remembered containers within reach, nearest first.
 */
public final class RememberedStores extends PairAbility<RememberedStores.Config> {
  static final Id CUE = Id.adapt("discovery/remembered_stores");
  private static final Id BARREL_OPEN = Id.minecraft("block.barrel.open");
  private static final int LONGS_PER_STORE = 3;

  private final MutationStore.PlayerSlot<long[]> stores;
  private final Map<UUID, Long> lastBulk = playerState();

  public RememberedStores(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
    stores = MutationStore.player(this, "stores", DataCodecs.LONG_ARRAY, storeBytes());
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level) + " blocks", 1);
    statLore(v, remembered(level), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(InventoryOpenEvent e) {
    BlockRef block = e.holderBlock();
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (block == null || level <= 0 || !NodeRules.isContainer(block.type())) {
      return;
    }
    remember(player, block, level);
  }

  /** Puts the container at the newest end of the player's memory, dropping the oldest past the level's cap. */
  void remember(PlayerRef player, BlockRef block, int level) {
    List<Stored> kept = decode(stores.getOr(player, () -> new long[0]));
    Stored entry = new Stored(block.world().uid(), block.x(), block.y(), block.z());
    kept.remove(entry);
    kept.add(entry);
    int cap = remembered(level);
    while (kept.size() > cap) {
      kept.removeFirst();
    }
    stores.set(player, encode(kept));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerRecipeBookClickEvent e) {
    PlayerRef player = e.player();
    if (e.recipe() == null || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRecipeBookClickEvent e = context(PlayerRecipeBookClickEvent.class);
    PlayerRef player = use.player();
    RecipeView recipe = e == null ? null : AdaptApi.platform().recipes().recipe(e.recipe()).orElse(null);
    if (recipe == null || recipe.kind() == RecipeView.Kind.OTHER) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().millis();
    Long previous = lastBulk.get(player.uuid());
    if (e.makeAll() && previous != null && now - previous < getConfig().bulkRefillMillis) {
      return Outcome.MISSED;
    }
    List<BlockRef> nearest = reachable(player, use.level());
    if (nearest.isEmpty()) {
      return Outcome.MISSED;
    }
    List<Workshop.Move> moves = Workshop.pullFrom(player, recipe, e.makeAll(), nearest);
    if (moves.isEmpty()) {
      return Outcome.MISSED;
    }
    if (e.makeAll()) {
      lastBulk.put(player.uuid(), now);
      HudStatus.cooldown(player, this, getConfig().bulkRefillMillis);
    }
    show(player, moves);
    return Outcome.QUIET;
  }

  /**
   * Remembered containers in the player's world within reach and in loaded chunks, nearest first, at most the per
   * craft cap; a remembered block that is no longer a container is skipped.
   */
  List<BlockRef> reachable(PlayerRef player, int level) {
    Loc at = player.location();
    WorldRef world = player.world();
    double reach = reach(level);
    double reachSquared = reach * reach;
    List<BlockRef> found = new ArrayList<>();
    for (Stored entry : decode(stores.getOr(player, () -> new long[0]))) {
      if (!entry.world().equals(world.uid()) || !world.isChunkLoaded(entry.x() >> 4, entry.z() >> 4)) {
        continue;
      }
      BlockRef block = world.blockAt(entry.x(), entry.y(), entry.z());
      if (NodeRules.isContainer(block.type()) && block.center().distanceSquared(at) <= reachSquared) {
        found.add(block);
      }
    }
    found.sort(Comparator.comparingDouble((BlockRef block) -> block.center().distanceSquared(at)));
    return found.size() > getConfig().maxContainersPerCraft ? List.copyOf(found.subList(0, getConfig().maxContainersPerCraft)) : found;
  }

  /** Each pulled stack flies from its container; the owner alone sees a brass line from each source to the hand. */
  private void show(PlayerRef player, List<Workshop.Move> moves) {
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    Set<Loc> sources = new HashSet<>();
    for (Workshop.Move move : moves) {
      if (move.at() != null) {
        FidelityKit.fly(move.item(), move.at(), player);
        sources.add(move.at());
      }
    }
    for (Loc source : sources) {
      FxArgs args = FxArgs.builder().entity("viewer", player.uuid()).vector("to", hand.position())
          .integer("ticks", getConfig().lineTicks).build();
      cue(source, new FxCue(CUE, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.only(player)
          .line(Particles.dust(SkillMaterial.DISCOVERY_BRASS, 0.6F), hand.x(), hand.y(), hand.z(),
              Math.max(2, (int) Math.ceil(source.distance(hand) * 2D)))
          .sound(BARREL_OPEN, 0.4F, 1.1F));
    }
  }

  int reach(int level) {
    return Math.max(0, byLevel(getConfig().reachByLevel, level));
  }

  int remembered(int level) {
    return Math.max(0, byLevel(getConfig().rememberedByLevel, level));
  }

  private int storeBytes() {
    int most = 0;
    for (int cap : getConfig().rememberedByLevel) {
      most = Math.max(most, cap);
    }
    return most * LONGS_PER_STORE * Long.BYTES;
  }

  private static List<Stored> decode(long[] packed) {
    List<Stored> out = new ArrayList<>();
    for (int index = 0; index + LONGS_PER_STORE <= packed.length; index += LONGS_PER_STORE) {
      long pos = packed[index + 2];
      out.add(new Stored(new UUID(packed[index], packed[index + 1]), (int) (pos >> 38), (int) (pos << 52 >> 52),
          (int) (pos << 26 >> 38)));
    }
    return out;
  }

  private static long[] encode(List<Stored> kept) {
    long[] packed = new long[kept.size() * LONGS_PER_STORE];
    for (int index = 0; index < kept.size(); index++) {
      Stored entry = kept.get(index);
      int base = index * LONGS_PER_STORE;
      packed[base] = entry.world().getMostSignificantBits();
      packed[base + 1] = entry.world().getLeastSignificantBits();
      packed[base + 2] = ((long) entry.x() & 0x3FFFFFFL) << 38 | ((long) entry.z() & 0x3FFFFFFL) << 12 | (long) entry.y() & 0xFFFL;
    }
    return packed;
  }

  private record Stored(UUID world, int x, int y, int z) {
  }

  @ConfigDescription("Recipe book clicks pull missing ingredients from containers you have opened before, within reach.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far a remembered container may be at levels 1, 2 and 3, in blocks.", impact = "Higher values reach farther into your stores.")
    int[] reachByLevel = {32, 64, 128};
    @ConfigDoc(value = "Containers remembered at levels 1, 2 and 3; the oldest opened is forgotten first.", impact = "Higher values remember more containers.")
    int[] rememberedByLevel = {64, 128, 256};
    @ConfigDoc(value = "Most containers read for one recipe click, nearest first.", impact = "Higher values search more containers and cost more per click.")
    int maxContainersPerCraft = 16;
    @ConfigDoc(value = "Time between two shift-click refills, in milliseconds.", impact = "Lower values let shift-crafting refill faster.")
    long bulkRefillMillis = 1000L;
    @ConfigDoc(value = "Ticks the line to a source container stays up.", impact = "Higher values keep the line longer.")
    int lineTicks = 20;
  }
}
