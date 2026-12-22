package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.MaterialValues;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.crafting.Workshop;
import art.arcane.adapt.content.golem.node.NodeRules;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Crafting, first ability: any build that runs short of a stair, slab, wall or other shape cuts it
 * from the base blocks you carry, by the server's stonecutter and crafting recipes at their exact yields. It pays hand
 * placements that run out of a stack, Builder's Wand faces, chalk fills and template stamps. Level 2 also cuts from
 * bundles, backpacks and shulker boxes, level 3 from containers you placed near you. Pieces a recipe makes beyond the
 * one needed stay in your inventory for the next block.
 */
public final class CuttingOnTheFly extends Signature<CuttingOnTheFly.Config> {
  private static final Id KEY = Id.adapt("architect/cutting_on_the_fly");
  private final Map<Id, Cuts> cuts = new ConcurrentHashMap<>();
  private final Map<UUID, Long> cued = playerState();
  private final Map<UUID, Scan> scans = playerState();

  public CuttingOnTheFly(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("stonecutter"));
  }

  @Override
  protected void onRuntimeActivated() {
    ArchitectSupplyPayment.addSource(KEY, this::payment);
    ArchitectSupplyLine.onShort(KEY, this::cutForHand);
  }

  @Override
  public void unregister() {
    ArchitectSupplyPayment.removeSource(KEY);
    ArchitectSupplyLine.removeShort(KEY);
    cuts.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, onOff(level >= getConfig().carriedLevel), 1);
    statLore(v, onOff(level >= getConfig().placedLevel), 2);
    statLore(v, (int) getConfig().placedRange, 3);
  }

  @Override
  public long cooldownMillis(int level) {
    return 0L;
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  /** Pays one shape for a build by cutting it, or null when this player cannot cut it. */
  private @Nullable BuildPayment payment(PlayerRef player, ItemRef unit) {
    int level = getActiveLevel(player);
    if (level <= 0 || !usable() || !requirementsMet(player) || !plain(unit) || recipes(unit.type()).isEmpty()) {
      return null;
    }
    return new Cut(player, level);
  }

  /** The stack of {@code template} for an empty hand that ran out of its stack, cut from base blocks. */
  private @Nullable ItemRef cutForHand(PlayerRef player, ItemRef template) {
    int level = getActiveLevel(player);
    if (level <= 0 || !usable() || !requirementsMet(player) || !plain(template) || recipes(template.type()).isEmpty()) {
      return null;
    }
    int made = 0;
    while (made < Math.max(1, getConfig().handPieces)) {
      int more = cut(player, level, template.type());
      if (more <= 0) {
        break;
      }
      made += more;
    }
    return made <= 0 ? null : items().create(template.type(), made);
  }

  /** A payment that cuts each block it is asked for; surplus pieces of a recipe go to the inventory. */
  private final class Cut implements BuildPayment {
    private final PlayerRef player;
    private final int level;

    private Cut(PlayerRef player, int level) {
      this.player = player;
      this.level = level;
    }

    @Override
    public @Nullable ItemRef take(ItemRef unit) {
      int made = cut(player, level, unit.type());
      if (made <= 0) {
        return null;
      }
      if (made > 1) {
        BuildPayment.give(player, List.of(items().create(unit.type(), made - 1)));
      }
      return items().create(unit.type(), 1);
    }

    @Override
    public void giveBack(ItemRef taken) {
      BuildPayment.give(player, List.of(taken));
    }
  }

  /** Runs the best recipe for {@code shape} the player can pay once; how many pieces it made, 0 when none could be paid. */
  private int cut(PlayerRef player, int level, Id shape) {
    for (MaterialValues.Recipe recipe : recipes(shape)) {
      if (pay(player, level, recipe)) {
        int made = recipe.output().amount();
        addStat(player, "architect.cutting-on-the-fly.cut", made);
        cued(player, shape);
        return made;
      }
    }
    return 0;
  }

  private void cued(PlayerRef player, Id shape) {
    long now = System.currentTimeMillis();
    Long last = cued.get(player.uuid());
    if (last != null && now - last < getConfig().cueGapMillis) {
      return;
    }
    cued.put(player.uuid(), now);
    cue(player.location().add(0D, 1.2D, 0D), FxCue.of(ArchitectDeclarations.Cues.CUTTING_ON_THE_FLY), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
        });
  }

  /** Takes the recipe's inputs: the inventory first, then each tier the level reaches. Nothing is taken unless all can be. */
  private boolean pay(PlayerRef player, int level, MaterialValues.Recipe recipe) {
    PlayerInventoryRef inventory = player.inventory();
    for (MaterialValues.Count input : recipe.inputs()) {
      if (!stock(player, level, input.material(), input.amount())) {
        return false;
      }
    }
    List<ItemRef> taken = new ArrayList<>(recipe.inputs().size());
    for (MaterialValues.Count input : recipe.inputs()) {
      int removed = inventory.removeSimilar(items().create(input.material(), 1), input.amount());
      if (removed > 0) {
        taken.add(items().create(input.material(), removed));
      }
      if (removed < input.amount()) {
        BuildPayment.give(player, taken);
        return false;
      }
    }
    return true;
  }

  /** Moves base blocks into the inventory from the tiers the level reaches until it holds {@code needed}. */
  private boolean stock(PlayerRef player, int level, Id base, int needed) {
    ItemRef template = items().create(base, 1);
    int have = count(player.inventory(), template);
    ArchitectSupplyLine supply = level >= getConfig().carriedLevel
        ? ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class) : null;
    while (have < needed && supply != null) {
      ItemRef pulled = supply.pullFromContainers(player, template);
      if (pulled == null || pulled.isEmpty() || !plain(pulled)) {
        break;
      }
      have += pulled.amount();
      BuildPayment.give(player, List.of(pulled));
    }
    if (have < needed && level >= getConfig().placedLevel) {
      for (BlockRef block : placed(player)) {
        InventoryRef inventory = block.container();
        while (have < needed && inventory != null && inventory.containsAtLeast(template, 1) && mayOpen(player, block)) {
          ItemRef one = BuildPayment.container(inventory, player).take(template);
          if (one == null) {
            break;
          }
          have += one.amount();
          BuildPayment.give(player, List.of(one));
        }
      }
    }
    return have >= needed;
  }

  private static int count(PlayerInventoryRef inventory, ItemRef template) {
    int total = 0;
    for (ItemRef item : inventory.contents()) {
      if (item != null && !item.isEmpty() && item.isSimilar(template)) {
        total += item.amount();
      }
    }
    return total;
  }

  private boolean mayOpen(PlayerRef player, BlockRef block) {
    List<BlockRef> halves = block.containerHalves();
    return !halves.isEmpty() && Workshop.mayOpen(player, halves, this);
  }

  private record Scan(long until, List<BlockRef> containers) {
  }

  /** The containers the player placed within range, nearest first; chunks not loaded or owned elsewhere are skipped. */
  private List<BlockRef> placed(PlayerRef player) {
    long now = System.currentTimeMillis();
    Scan cached = scans.get(player.uuid());
    if (cached != null && cached.until() > now) {
      return cached.containers();
    }
    Loc at = player.location();
    WorldRef world = at.world();
    double range = getConfig().placedRange;
    int reach = (int) Math.ceil(range);
    List<BlockRef> found = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (int cx = (at.blockX() - reach) >> 4; cx <= (at.blockX() + reach) >> 4; cx++) {
      for (int cz = (at.blockZ() - reach) >> 4; cz <= (at.blockZ() + reach) >> 4; cz++) {
        if (!world.isChunkLoaded(cx, cz) || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(world, cx, cz))) {
          continue;
        }
        for (BlockRef block : world.blockEntities(cx, cz)) {
          OwnedPlacements.Mark mark = NodeRules.isContainer(block.type()) && block.center().distance(at) <= range
              ? OwnedPlacements.at(block) : null;
          if (mark != null && mark.owner().equals(player.uuid())) {
            found.add(block);
          }
        }
      }
    }
    found.sort(Comparator.comparingDouble((BlockRef block) -> block.center().distanceSquared(at)));
    List<BlockRef> halves = new ArrayList<>();
    for (BlockRef block : found) {
      List<BlockRef> both = block.containerHalves();
      if (!both.isEmpty() && seen.add(both.getFirst().pos().toString())) {
        halves.add(block);
      }
    }
    scans.put(player.uuid(), new Scan(now + getConfig().scanMillis, List.copyOf(halves)));
    return halves;
  }

  /**
   * The crafting and stonecutter recipes that make {@code shape}, best yield first; kept per shape until the server's
   * recipe index hands out a new list, as it does after a reload.
   */
  List<MaterialValues.Recipe> recipes(Id shape) {
    List<MaterialValues.Recipe> source = MaterialValues.recipes(shape);
    Cuts cached = cuts.get(shape);
    if (cached != null && cached.source() == source) {
      return cached.usable();
    }
    List<MaterialValues.Recipe> usable = new ArrayList<>();
    for (MaterialValues.Recipe recipe : source) {
      if (cuttable(recipe, shape)) {
        usable.add(recipe);
      }
    }
    usable.sort(Comparator.comparingDouble(CuttingOnTheFly::yield).reversed());
    Cuts fresh = new Cuts(source, List.copyOf(usable));
    cuts.put(shape, fresh);
    return fresh.usable();
  }

  /** A crafting table or stonecutter recipe for {@code shape} with real inputs, none of them the shape itself. */
  static boolean cuttable(MaterialValues.Recipe recipe, Id shape) {
    MaterialValues.Count output = recipe.output();
    List<MaterialValues.Count> inputs = recipe.inputs();
    if ((recipe.kind() != MaterialValues.Kind.CRAFTING && recipe.kind() != MaterialValues.Kind.STONECUTTING)
        || output.amount() <= 0 || !shape.equals(output.material()) || inputs.isEmpty()) {
      return false;
    }
    for (MaterialValues.Count input : inputs) {
      if (input.amount() <= 0 || shape.equals(input.material())) {
        return false;
      }
    }
    return true;
  }

  private static double yield(MaterialValues.Recipe recipe) {
    int spent = 0;
    for (MaterialValues.Count input : recipe.inputs()) {
      spent += input.amount();
    }
    return recipe.output().amount() / (double) Math.max(1, spent);
  }

  private static String onOff(boolean on) {
    return Text.key(on ? "adapt.preferences.on" : "adapt.preferences.off").resolve();
  }

  private static boolean plain(ItemRef unit) {
    return unit.isSimilar(items().create(unit.type(), 1));
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  private record Cuts(List<MaterialValues.Recipe> source, List<MaterialValues.Recipe> usable) {
  }

  @ConfigDescription("Builds and hand placements that run short of a shape cut it from the base blocks you carry.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Level from which base blocks are also taken from carried bundles, backpacks and shulker boxes.", impact = "Lower values reach carried containers sooner.")
    int carriedLevel = 2;
    @ConfigDoc(value = "Level from which base blocks are also taken from containers you placed near you.", impact = "Lower values reach placed containers sooner.")
    int placedLevel = 3;
    @ConfigDoc(value = "Blocks around you within which containers you placed are read.", impact = "Higher values reach farther chests.")
    double placedRange = 24D;
    @ConfigDoc(value = "Pieces cut for an empty hand when a placement runs out of its stack.", impact = "Higher values refill the hand with more at once.")
    int handPieces = 16;
    @ConfigDoc(value = "Milliseconds a list of placed containers is reused before it is read again.", impact = "Higher values cost less per block but notice new chests later.")
    long scanMillis = 1_000L;
    @ConfigDoc(value = "Least milliseconds between two cutting cues for one player.", impact = "Higher values show fewer cues in a long build.")
    long cueGapMillis = 250L;
  }
}
