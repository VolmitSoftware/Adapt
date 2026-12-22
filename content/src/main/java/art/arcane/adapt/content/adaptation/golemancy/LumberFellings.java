package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class LumberFellings {
  static final long STALE_MILLIS = 60_000L;
  static final long REPLANT_RETRY_MILLIS = 5_000L;
  static final long REPLANT_LIFETIME_MILLIS = 300_000L;

  private static final Id AIR = Id.minecraft("air");
  private static final Id CRIMSON_FUNGUS = Id.minecraft("crimson_fungus");
  private static final Id WARPED_FUNGUS = Id.minecraft("warped_fungus");
  private static final int PAIRED_SAPLINGS = 4;

  private final Map<Key, Felling> fellings = new ConcurrentHashMap<>();

  LumberFellings() {
  }

  /**
   * Fells the whole natural tree the log {@code base} belongs to, 2x2 trunks and crown included, clears its leaves and replants
   * from the saplings the felling dropped. Every block goes through the owner's break and place checks; a tree with a block the
   * owner may not break, one a player built, or more than {@code logCap} logs is left standing. Everything dropped goes to
   * {@code drops} except the saplings that were replanted. False when nothing was felled.
   */
  public static boolean fell(PlayerRef owner, BlockRef base, int logCap, Consumer<List<ItemRef>> drops) {
    Adaptation<?> policy = GolemancyRuntime.protectionPolicy().orElse(null);
    if (policy == null || owner == null || base == null || drops == null || logCap < 1) {
      return false;
    }
    WorldRef world = base.world();
    WorldTreeView view = new WorldTreeView(world, (BlockRef block) -> policy.canBlockBreak(owner, block.location()), XpProvenance::isPlayerPlaced);
    LumberTrees.Survey survey = LumberTrees.survey(view, base.x(), base.y(), base.z(), new LumberTrees.Reach(true, TreeBlocks.stem(base.type()), logCap));
    if (survey.verdict() != LumberTrees.Verdict.NATURAL || !view.complete()) {
      return false;
    }
    LumberTrees.Tree tree = survey.tree();
    List<LumberTrees.Part> leaves = LumberTrees.leafCandidates(view, tree.parts());
    for (LumberTrees.Part part : tree.parts()) {
      if (!policy.canBlockBreak(owner, world.blockAt(part.x(), part.y(), part.z()).location())) {
        return false;
      }
    }
    List<ItemRef> dropped = new ArrayList<>(tree.parts().size() * 2);
    for (LumberTrees.Part part : tree.parts()) {
      BlockRef block = world.blockAt(part.x(), part.y(), part.z());
      dropped.addAll(block.drops(null, null));
      block.setType(AIR, true);
    }
    for (LumberTrees.Part leaf : leaves) {
      BlockRef block = world.blockAt(leaf.x(), leaf.y(), leaf.z());
      if (TreeBlocks.leaves(block.type()) && policy.canBlockBreak(owner, block.location())) {
        dropped.addAll(block.drops(null, null));
        block.setType(AIR, true);
      }
    }
    replant(policy, owner, world, tree, dropped);
    drops.accept(dropped);
    return true;
  }

  private static void replant(Adaptation<?> policy, PlayerRef owner, WorldRef world, LumberTrees.Tree tree, List<ItemRef> dropped) {
    Id sapling = tree.sapling();
    if (sapling == null) {
      return;
    }
    boolean pair = !tree.nether() && tree.square() && plantableAll(policy, owner, world, tree.bases(), sapling);
    List<LumberTrees.Part> spots = pair ? tree.bases() : List.of();
    if (spots.isEmpty() && TreeBlocks.growsAlone(sapling) && plantable(policy, owner, world, tree.base(), sapling)) {
      spots = List.of(tree.base());
    }
    int needed = pair ? PAIRED_SAPLINGS : 1;
    if (spots.isEmpty() || !takeSaplings(dropped, sapling, needed)) {
      return;
    }
    for (LumberTrees.Part spot : spots) {
      world.blockAt(spot.x(), spot.y(), spot.z()).setType(sapling, true);
    }
  }

  private static boolean plantableAll(Adaptation<?> policy, PlayerRef owner, WorldRef world, List<LumberTrees.Part> spots, Id sapling) {
    for (LumberTrees.Part spot : spots) {
      if (!plantable(policy, owner, world, spot, sapling)) {
        return false;
      }
    }
    return true;
  }

  private static boolean plantable(Adaptation<?> policy, PlayerRef owner, WorldRef world, LumberTrees.Part spot, Id sapling) {
    BlockRef at = world.blockAt(spot.x(), spot.y(), spot.z());
    if (!TreeBlocks.air(at.type())) {
      return false;
    }
    Id below = world.blockAt(spot.x(), spot.y() - 1, spot.z()).type();
    boolean footing = CRIMSON_FUNGUS.equals(sapling) || WARPED_FUNGUS.equals(sapling) ? TreeBlocks.nylium(below) : TreeBlocks.soil(below);
    return footing && policy.canBlockPlace(owner, at.location());
  }

  private static boolean takeSaplings(List<ItemRef> dropped, Id sapling, int amount) {
    int held = 0;
    for (ItemRef item : dropped) {
      if (item != null && item.type().equals(sapling)) {
        held += item.amount();
      }
    }
    if (held < amount) {
      return false;
    }
    int left = amount;
    for (int index = 0; index < dropped.size() && left > 0; index++) {
      ItemRef item = dropped.get(index);
      if (item == null || !item.type().equals(sapling)) {
        continue;
      }
      int used = Math.min(left, item.amount());
      left -= used;
      if (used == item.amount()) {
        dropped.remove(index);
        index--;
      } else {
        dropped.set(index, item.copyWithAmount(item.amount() - used));
      }
    }
    return true;
  }

  Optional<Felling> get(UUID world, int x, int y, int z) {
    return Optional.ofNullable(fellings.get(new Key(world, x, y, z)));
  }

  Felling start(UUID world, LumberTrees.Tree tree, long nowMillis) {
    LumberTrees.Part base = tree.base();
    Felling felling = new Felling(tree, nowMillis);
    fellings.put(new Key(world, base.x(), base.y(), base.z()), felling);
    return felling;
  }

  void finish(UUID world, Felling felling) {
    LumberTrees.Part base = felling.tree().base();
    fellings.remove(new Key(world, base.x(), base.y(), base.z()), felling);
  }

  void sweep(long nowMillis) {
    fellings.values().removeIf(felling -> felling.expired(nowMillis) || nowMillis - felling.touchedAt() >= STALE_MILLIS);
  }

  boolean pending() {
    return !fellings.isEmpty();
  }

  void forget() {
    fellings.clear();
  }

  static final class Felling {
    private final LumberTrees.Tree tree;
    private volatile int cursor;
    private volatile long touchedAt;
    private volatile long settleUntil;
    private volatile List<LumberTrees.Part> leaves;
    private volatile int swept;
    private volatile long replantUntil;
    private volatile long replantAt;

    private Felling(LumberTrees.Tree tree, long nowMillis) {
      this.tree = tree;
      this.touchedAt = nowMillis;
    }

    LumberTrees.Tree tree() {
      return tree;
    }

    int cursor() {
      return cursor;
    }

    void advance(int next) {
      cursor = Math.max(cursor, Math.min(next, tree.parts().size()));
    }

    boolean felled() {
      return cursor >= tree.parts().size();
    }

    boolean settling() {
      return leaves != null;
    }

    void settle(long untilMillis, List<LumberTrees.Part> sweep) {
      settleUntil = untilMillis;
      leaves = List.copyOf(sweep);
    }

    long settleUntil() {
      return settleUntil;
    }

    List<LumberTrees.Part> leaves() {
      List<LumberTrees.Part> current = leaves;
      return current == null ? List.of() : current;
    }

    int swept() {
      return swept;
    }

    void sweptTo(int next) {
      swept = Math.max(swept, Math.min(next, leaves().size()));
    }

    boolean sweptAll() {
      return swept >= leaves().size();
    }

    boolean replanting() {
      return replantUntil > 0L;
    }

    void retryReplant(long nowMillis) {
      if (!replanting()) {
        replantUntil = nowMillis + REPLANT_LIFETIME_MILLIS;
      }
      replantAt = nowMillis + REPLANT_RETRY_MILLIS;
    }

    boolean replantReady(long nowMillis) {
      return replanting() && nowMillis >= replantAt && !expired(nowMillis);
    }

    boolean expired(long nowMillis) {
      return replanting() && nowMillis >= replantUntil;
    }

    void touch(long nowMillis) {
      touchedAt = nowMillis;
    }

    long touchedAt() {
      return touchedAt;
    }
  }

  private record Key(UUID world, int x, int y, int z) {
  }
}
