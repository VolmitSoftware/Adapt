package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.AxeWoodVeinminer;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.golemancy.GolemFirstChopEvent;
import art.arcane.adapt.content.adaptation.golemancy.LumberFellings;
import art.arcane.adapt.content.golem.GolemCargo;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Golemancy leading Axes, first ability: felling a natural tree with Wood-Miner sends your golems to fell the nearest
 * natural trees around it, whole, and Lumber golems fell whole trees at home from their first chop.
 */
public final class FellingCrew extends PairAbility<FellingCrew.Config> {
  private static final Id IRON_AXE = Id.minecraft("iron_axe");
  private final Id key;
  private volatile boolean live = true;

  public FellingCrew(MutationSlot slot) {
    super(slot, Config.class, IRON_AXE);
    key = Id.adapt("golemancy/felling_crew");
    AxeFelling.onFelled(key, (PlayerRef player, Adaptation<?> by, BlockRef base, List<BlockRef> logs) -> {
      if (live && (by instanceof AxeWoodVeinminer || by instanceof Timberfall) && getActiveLevel(player) > 0) {
        fire(player, null, base.center(), Mutations.farmed(base), new Stand(base));
      }
    });
  }

  @Override
  public void unregister() {
    live = false;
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
    statLore(v, Format.f(byLevel(getConfig().groveRadiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().treesByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().lumberLogsByLevel, level), 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  /** A Lumber golem's first chop at home brings the whole tree down for its owner. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemFirstChopEvent e) {
    PlayerRef owner = e.owner();
    int level = getActiveLevel(owner);
    BlockRef stump = level > 0 ? GolemWork.target(e.golem(), e.task()) : null;
    if (stump == null || !ItemKinds.isLog(stump.type()) || Mutations.farmed(stump)) {
      return;
    }
    GolemHandle golem = e.golem();
    BlockStateRef look = stump.state();
    List<ItemRef> haul = new ArrayList<>();
    if (LumberFellings.fell(owner, stump, byLevel(getConfig().lumberLogsByLevel, level), haul::addAll)) {
      GolemWork.deliver(golem, haul);
      crewCue(owner, golem.entity(), stump, look);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Stand stand = context(Stand.class);
    PlayerRef player = use.player();
    if (stand == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    List<GolemHandle> crew = Golems.near(player, getConfig().golemRadius, (GolemHandle h) -> true);
    if (crew.isEmpty()) {
      return Outcome.MISSED;
    }
    List<BlockRef> trunks = trunks(stand.base(), (int) byLevel(getConfig().groveRadiusByLevel, level),
        byLevel(getConfig().treesByLevel, level) * getConfig().candidatesPerTree);
    if (trunks.isEmpty()) {
      return Outcome.MISSED;
    }
    Grove grove = new Grove(player, crew, trunks, byLevel(getConfig().treesByLevel, level), byLevel(getConfig().lumberLogsByLevel, level));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    next(grove);
    return Outcome.QUIET;
  }

  /** Bases of the natural trees within {@code radius} of {@code origin}, nearest first, at most {@code limit}. */
  private List<BlockRef> trunks(BlockRef origin, int radius, int limit) {
    WorldRef world = origin.world();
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
          BlockRef block = world.blockAt(origin.x() + dx, origin.y() + dy, origin.z() + dz);
          if (ItemKinds.isLog(block.type()) && !ItemKinds.isLog(world.blockAt(block.x(), block.y() - 1, block.z()).type())
              && !XpProvenance.isPlayerPlaced(block)) {
            bases.add(block);
          }
        }
      }
    }
    bases.sort(Comparator.comparingDouble((BlockRef b) -> distance(b, origin)));
    return bases.size() > limit ? new ArrayList<>(bases.subList(0, limit)) : bases;
  }

  private static double distance(BlockRef a, BlockRef b) {
    double dx = a.x() - b.x();
    double dy = a.y() - b.y();
    double dz = a.z() - b.z();
    return dx * dx + dy * dy + dz * dz;
  }

  /** Takes the next standing candidate, or ends the grove when its trees are felled or the candidates run out. */
  private void next(Grove grove) {
    while (grove.felled < grove.trees && grove.index < grove.trunks.size()) {
      BlockRef base = grove.trunks.get(grove.index++);
      if (!ItemKinds.isLog(base.world().blockAt(base.x(), base.y(), base.z()).type()) || grove.failedNear(base, getConfig().trunkGap)) {
        continue;
      }
      long delay = Math.max(1L, getConfig().stepTicks);
      if (AdaptApi.scheduler().runAt(base.location(), () -> fellOne(grove, base), delay)) {
        return;
      }
    }
  }

  private void fellOne(Grove grove, BlockRef base) {
    GolemHandle golem = grove.golemFor(base);
    MobRef body = golem.entity();
    BlockStateRef look = base.state();
    List<ItemRef> haul = new ArrayList<>();
    if (LumberFellings.fell(grove.player, base, grove.logCap, haul::addAll)) {
      grove.felled++;
      grove.assigned.merge(golem.id(), 1, Integer::sum);
      crewCue(grove.player, body, base, look);
      AdaptApi.scheduler().runEntity(grove.player, () -> deliver(grove.player, golem, haul));
    } else {
      grove.failed.add(base);
    }
    next(grove);
  }

  /** Logs, sticks, apples and saplings go to the owner; what does not fit goes to the golem's cargo, then the ground. */
  private static void deliver(PlayerRef player, GolemHandle golem, List<ItemRef> haul) {
    List<ItemRef> overflow = new ArrayList<>();
    for (ItemRef item : haul) {
      if (item != null && !item.isEmpty()) {
        overflow.addAll(player.inventory().addItem(item));
      }
    }
    List<ItemRef> left = GolemCargo.carry(golem, overflow);
    Loc at = golem.entity().location();
    for (ItemRef item : left) {
      if (item != null && !item.isEmpty() && at.world() != null) {
        at.world().dropItemNaturally(at.position(), item);
      }
    }
  }

  private void crewCue(PlayerRef owner, MobRef golem, BlockRef base, BlockStateRef look) {
    Loc at = base.center();
    Vec3 toGolem = golem.location().position().subtract(at.position());
    FxArgs args = FxArgs.builder().vector("golem", toGolem).id("log", look.type()).build();
    AdaptApi.scheduler().runEntity(golem, () -> {
      golem.lookAt(at);
      ItemRef axe = AdaptApi.platform().host().items().create(IRON_AXE, 1);
      GolemHands.hold(golem, axe, getConfig().swingTicks);
    });
    cue(at, new FxCue(GolemancyDeclarations.CUE_FELLING_CREW, args), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(look), 14, 0D, 1.2D, 0D, 0.5D, 0.1D)
            .sound(Sounds.BLOCK_WOOD_BREAK, 0.9F, 0.8F));
  }

  /** The felled tree a grove runs from. */
  private record Stand(BlockRef base) {
  }

  /** One grove in progress: the golems, the candidate trunks and what is done. */
  private static final class Grove {
    final PlayerRef player;
    final List<GolemHandle> crew;
    final List<BlockRef> trunks;
    final int trees;
    final int logCap;
    final Map<UUID, Integer> assigned = new HashMap<>();
    final List<BlockRef> failed = new ArrayList<>();
    int index;
    int felled;

    Grove(PlayerRef player, List<GolemHandle> crew, List<BlockRef> trunks, int trees, int logCap) {
      this.player = player;
      this.crew = crew;
      this.trunks = trunks;
      this.trees = trees;
      this.logCap = logCap;
    }

    /** The golem with the fewest trees so far, nearest the base among ties. */
    GolemHandle golemFor(BlockRef base) {
      return crew.stream().min(Comparator.comparingInt((GolemHandle h) -> assigned.getOrDefault(h.id(), 0))
          .thenComparingDouble((GolemHandle h) -> h.entity().location().position().distanceSquared(base.center().position()))).orElseThrow();
    }

    boolean failedNear(BlockRef base, int gap) {
      for (BlockRef bad : failed) {
        if (Math.abs(bad.x() - base.x()) < Math.max(1, gap) && Math.abs(bad.z() - base.z()) < Math.max(1, gap)) {
          return true;
        }
      }
      return false;
    }
  }

  @ConfigDescription("Felling a tree with Wood-Miner sends your golems to fell the trees around it, and Lumber golems fell whole trees at home.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from your tree your golems look for trees within at levels 1, 2 and 3.", impact = "Higher values clear a wider grove.")
    double[] groveRadiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Most trees your golems fell in one grove at levels 1, 2 and 3.", impact = "Higher values clear more trees per fell.")
    int[] treesByLevel = {3, 6, 10};
    @ConfigDoc(value = "Most logs of one tree a golem fells whole, on a grove and at a Lumber node, at levels 1, 2 and 3.", impact = "Higher values fell bigger trees.")
    int[] lumberLogsByLevel = {64, 128, 256};
    @ConfigDoc(value = "Blocks from you within which golems join a grove.", impact = "Higher values call golems from farther away.")
    double golemRadius = 24D;
    @ConfigDoc(value = "Candidate trunks scanned per tree to fell, so claimed or placed trees do not use up the count.", impact = "Higher values skip more refused trees.")
    int candidatesPerTree = 4;
    @ConfigDoc(value = "Blocks above and below your tree a trunk base may stand.", impact = "Higher values find trees on steeper ground.")
    int verticalReach = 6;
    @ConfigDoc(value = "Blocks around your felled trunk, and around a refused trunk, no other trunk is taken from.", impact = "Higher values skip more of a thick tree's other trunks.")
    int trunkGap = 2;
    @ConfigDoc(value = "Ticks between two trees of a grove falling.", impact = "Higher values spread the felling over more time.")
    int stepTicks = 4;
    @ConfigDoc(value = "Ticks a golem holds its axe out when it fells.", impact = "Higher values keep the axe in its hand longer.")
    int swingTicks = 20;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
