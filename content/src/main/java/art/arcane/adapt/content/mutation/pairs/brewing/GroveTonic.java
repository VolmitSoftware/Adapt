package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.AxeChop;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.AxeWoodVeinminer;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.brewing.BrewHold;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Axes, second ability: with your own Haste brew running, felling a natural tree with Axe Chop,
 * Timberfall or the wood veinminer fells the trees standing around it too, one after another, into your inventory, and
 * every tree you fell tops your Haste back up to its brewed length.
 */
public final class GroveTonic extends PairAbility<GroveTonic.Config> {
  private static final Id KEY = Id.adapt("brewing/grove_tonic");
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id MANGROVE_PROPAGULE = Id.minecraft("mangrove_propagule");
  private static final int SHUDDER = 0;
  private static final int SAPLINGS = 1;
  private final Set<UUID> felling = ConcurrentHashMap.newKeySet();
  private volatile boolean live = true;

  public GroveTonic(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("birch_sapling"));
    AxeFelling.onFelled(KEY, (PlayerRef player, Adaptation<?> by, BlockRef base, List<BlockRef> logs) -> {
      if (live && (by instanceof AxeChop || by instanceof AxeWoodVeinminer || by instanceof Timberfall)
          && !felling.contains(player.uuid()) && getActiveLevel(player) > 0 && Brews.ownBrew(player, HASTE) != null) {
        fire(player, null, base.center(), Mutations.farmed(base), new Stand(base));
      }
    });
  }

  @Override
  public void unregister() {
    live = false;
    felling.clear();
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraTreesByLevel, level), 1);
    statLore(v, byLevel(getConfig().radiusByLevel, level), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    Stand stand = context(Stand.class);
    PlayerRef player = use.player();
    if (stand == null || !BrewHold.refill(player, HASTE)) {
      return Outcome.MISSED;
    }
    List<BlockRef> trunks = trunks(player, stand.base(), byLevel(getConfig().radiusByLevel, use.level()));
    Trip trip = new Trip(player, trunks, byLevel(getConfig().extraTreesByLevel, use.level()));
    next(trip, 0);
    return Outcome.QUIET;
  }

  /** The bases of the natural trees around {@code center} within {@code radius}, nearest first. */
  private List<BlockRef> trunks(PlayerRef player, BlockRef center, int radius) {
    int reach = getConfig().verticalReach;
    int gap = getConfig().trunkGap;
    List<BlockRef> bases = new ArrayList<>();
    for (int dy = -reach; dy <= reach; dy++) {
      for (int dx = -radius; dx <= radius; dx++) {
        for (int dz = -radius; dz <= radius; dz++) {
          int apart = dx * dx + dz * dz;
          if (apart > radius * radius || apart < gap * gap) {
            continue;
          }
          BlockRef block = center.relative(dx, dy, dz);
          if (ItemKinds.isLog(block.type()) && !ItemKinds.isLog(block.relative(0, -1, 0).type()) && natural(block)
              && canBlockBreak(player, block.location())) {
            bases.add(block);
          }
        }
      }
    }
    bases.sort(Comparator.comparingDouble((BlockRef block) -> distance(block, center)));
    return bases;
  }

  private static double distance(BlockRef a, BlockRef b) {
    double dx = a.x() - b.x();
    double dy = a.y() - b.y();
    double dz = a.z() - b.z();
    return dx * dx + dy * dy + dz * dz;
  }

  private static boolean natural(BlockRef block) {
    return !XpProvenance.isPlayerPlaced(block) && !XpProvenance.hasPermanentPlayerModification(block) && !Mutations.farmed(block);
  }

  /** Looks for the next tree from {@code index}, shudders it and fells it a moment later. */
  private void next(Trip trip, int index) {
    int at = index;
    while (trip.done < trip.cap && at < trip.trunks.size()) {
      BlockRef base = trip.trunks.get(at);
      Timberfall.Tree tree = ItemKinds.isLog(base.type()) ? Timberfall.tree(trip.player, base, getConfig().maxTreeLogs) : null;
      at++;
      if (tree == null || !allNatural(tree)) {
        continue;
      }
      shudder(trip.player, base, tree.logs().size());
      int after = at;
      AdaptApi.scheduler().runAt(base.location(), () -> topple(trip, base, after), getConfig().shudderTicks);
      return;
    }
    if (trip.done > 0) {
      addStat(trip.player, "brewing.grove-tonic.trees", trip.done);
    }
  }

  private static boolean allNatural(Timberfall.Tree tree) {
    for (BlockRef log : tree.logs()) {
      if (!natural(log)) {
        return false;
      }
    }
    return true;
  }

  private void topple(Trip trip, BlockRef base, int after) {
    PlayerRef player = trip.player;
    Timberfall timberfall = owned(Timberfall.ID, Timberfall.class);
    Timberfall.Tree tree = timberfall == null ? null : Timberfall.tree(player, base, getConfig().maxTreeLogs);
    boolean axe = player.isOnline() && ItemKinds.isAxe(player.inventory().mainHand());
    if (!axe || tree == null || !allNatural(tree)) {
      next(trip, after);
      return;
    }
    int logs = tree.logs().size();
    int[] saplings = {0};
    boolean felled;
    felling.add(player.uuid());
    try {
      felled = timberfall.fell(player, base, (List<ItemRef> drops) -> {
        for (ItemRef drop : drops) {
          saplings[0] += sapling(drop) ? drop.amount() : 0;
          give(player, drop);
        }
      });
    } finally {
      felling.remove(player.uuid());
    }
    if (felled) {
      trip.done++;
      AdaptApi.scheduler().runEntity(player, () -> damageHand(player, logs));
      BrewHold.refill(player, HASTE);
      if (saplings[0] > 0) {
        saplings(player, base, saplings[0]);
      }
    }
    if (!AdaptApi.scheduler().runAt(base.location(), () -> next(trip, after), getConfig().gapTicks)) {
      next(trip, after);
    }
  }

  private static boolean sapling(ItemRef item) {
    return item.type().path().endsWith("_sapling") || MANGROVE_PROPAGULE.equals(item.type());
  }

  private static void give(PlayerRef player, ItemRef drop) {
    for (ItemRef rest : player.inventory().addItem(drop)) {
      player.world().dropItem(player.location().position(), rest);
    }
  }

  private void shudder(PlayerRef player, BlockRef base, int logs) {
    Rgb gold = BrewFx.color(HASTE);
    FxArgs args = FxArgs.builder().integer("phase", SHUDDER).integer("logs", logs).color("color", gold).build();
    cue(base.center(), new FxCue(BrewingDeclarations.Cues.GROVE_TONIC, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.blockCrack(base.state()), 6, 0.3D, 0.6D, 0.3D, 0.05D, 0D);
          fallback.particle(BrewFx.swirl(gold), 5, 0.3D, 0.8D, 0.3D, 0.02D, 0D);
          fallback.sound(Sounds.BLOCK_WOOD_BREAK, 0.6F, 0.8F);
        });
  }

  private void saplings(PlayerRef player, BlockRef base, int count) {
    FxArgs args = FxArgs.builder().integer("phase", SAPLINGS).integer("count", count).color("color", BrewFx.color(HASTE)).build();
    cue(base.center(), new FxCue(BrewingDeclarations.Cues.GROVE_TONIC, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.sound(Sounds.ITEM_CROP_PLANT, 0.5F, 1.1F));
  }

  private record Stand(BlockRef base) {
  }

  /** One felling's walk through the trees around it. */
  private static final class Trip {
    private final PlayerRef player;
    private final List<BlockRef> trunks;
    private final int cap;
    private int done;

    private Trip(PlayerRef player, List<BlockRef> trunks, int cap) {
      this.player = player;
      this.trunks = trunks;
      this.cap = cap;
    }
  }

  @ConfigDescription("With your Haste brew running, felling a tree fells the natural trees around it and refills your Haste.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most extra trees one felling brings down at levels 1, 2 and 3.", impact = "Higher values clear bigger stands per chop.")
    int[] extraTreesByLevel = {3, 6, 10};
    @ConfigDoc(value = "How far from the felled tree, in blocks, another trunk may stand at levels 1, 2 and 3.", impact = "Higher values reach farther trees.")
    int[] radiusByLevel = {4, 6, 8};
    @ConfigDoc(value = "How many blocks above and below the felled tree a trunk base is looked for.", impact = "Higher values find trees on slopes.")
    int verticalReach = 6;
    @ConfigDoc(value = "How many blocks from the felled trunk another log must stand to count as a different tree.", impact = "Higher values keep the felled tree's own stump and roots out of the count.")
    int trunkGap = 2;
    @ConfigDoc(value = "Most logs one extra tree is scanned for.", impact = "Higher values fell bigger trees whole.")
    int maxTreeLogs = 256;
    @ConfigDoc(value = "Ticks an extra tree shudders before it comes down.", impact = "Higher values give a longer warning.")
    int shudderTicks = 4;
    @ConfigDoc(value = "Ticks between one extra tree falling and the next one shuddering.", impact = "Higher values space the trees out.")
    int gapTicks = 3;
  }
}
