package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Chronos leading Herbalism, first ability: once per in-game day, the clock gesture in a field ages every crop
 * around you one stage, a few per tick. The growth counts as forced, like bone meal.
 */
public final class SeasonTurn extends Signature<SeasonTurn.Config> {
  private Subscription triggerHook = Subscription.NONE;
  private static final long DAY_TICKS = 24_000L;
  private final Map<UUID, Day> lastDay = new ConcurrentHashMap<>();
  private final Map<UUID, Long> searchedAt = new ConcurrentHashMap<>();

  public SeasonTurn(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("wheat"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public long cooldownMillis(int level) {
    return 0L;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(radius(level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    triggerHook = ChronosRewind.PRESSES.takeover(this, this::triggered);
  }

  @Override
  public void unregister() {
    triggerHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (SignatureKit.clockSwap(e) && getActiveLevel(player) > 0
        && fire(player, null, player.location(), false)) {
      e.setCancelled(true);
    }
  }

  private boolean triggered(PlayerRef player) {
    return getActiveLevel(player) > 0 && fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    searchedAt.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc center = player.location();
    Day day = new Day(center.world().uid(), center.world().fullTime() / DAY_TICKS);
    long now = System.currentTimeMillis();
    Long searched = searchedAt.get(player.uuid());
    if (day.equals(lastDay.get(player.uuid())) || (searched != null && now - searched < getConfig().searchGapMillis)) {
      return Outcome.MISSED;
    }
    Deque<BlockRef> crops = crops(center, radius(use.level()));
    if (crops.isEmpty()) {
      searchedAt.put(player.uuid(), now);
      return Outcome.MISSED;
    }
    lastDay.put(player.uuid(), day);
    int perTick = Math.max(1, getConfig().cropsPerTick);
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    task.set(AdaptApi.scheduler().repeatEntity(player, () -> {
      double x = 0D;
      double y = 0D;
      double z = 0D;
      int batch = 0;
      for (; batch < perTick && !crops.isEmpty(); batch++) {
        BlockRef crop = crops.pollFirst();
        x += crop.x();
        y += crop.y();
        z += crop.z();
        grow(player, crop);
      }
      if (batch > 0) {
        ChronosFidelity.accent(this, new Loc(center.world(), x / batch + 0.5D, y / batch, z / batch + 0.5D),
            ChronosCues.SEASON_TURN, FxArgs.EMPTY, player);
      }
      TaskHandle handle = task.get();
      if (crops.isEmpty() && handle != null) {
        handle.cancel();
      }
    }, 0, 1, crops::clear));
    return Outcome.INSTANT;
  }

  private Deque<BlockRef> crops(Loc center, double radius) {
    WorldRef world = center.world();
    int r = Math.max(1, (int) Math.ceil(radius));
    int height = Math.max(0, getConfig().verticalReach);
    double limit = radius * radius;
    Deque<BlockRef> crops = new ArrayDeque<>();
    for (int x = -r; x <= r; x++) {
      for (int z = -r; z <= r; z++) {
        if ((x * x) + (z * z) > limit) {
          continue;
        }
        for (int y = -height; y <= height; y++) {
          int blockY = center.blockY() + y;
          if (blockY < world.minHeight() || blockY >= world.maxHeight()) {
            continue;
          }
          Loc at = new Loc(world, center.blockX() + x, blockY, center.blockZ() + z);
          if (!AdaptApi.scheduler().owns(at)) {
            continue;
          }
          BlockRef block = world.blockAt(at);
          BlockStateRef state = block.state();
          if (HerbalismGrowables.isCrop(block.type()) && state.age() >= 0 && state.age() < state.maxAge()) {
            crops.add(block);
          }
        }
      }
    }
    return crops;
  }

  private void grow(PlayerRef player, BlockRef block) {
    BlockStateRef state = block.state();
    if (!HerbalismGrowables.isCrop(block.type()) || state.age() < 0 || state.age() >= state.maxAge()
        || !HerbalismGrowthPulses.mayGrow(this, player, block)) {
      return;
    }
    block.setState(state.with("age", Integer.toString(state.age() + 1)), true);
    XpProvenance.recordBonemeal(block);
    BlockStateRef grown = block.state();
    HerbalismGrowthAura.growFx(this, player, block, grown.age() >= grown.maxAge());
  }

  private record Day(UUID world, long day) {
  }

  double radius(int level) {
    return PairAbility.scaled(level, getMaxLevel(), getConfig().radiusAtFirstLevel, getConfig().radiusAtTopLevel);
  }

  @ConfigDescription("Once per in-game day, every crop around you grows one stage.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Radius of the field at level 1, in blocks.", impact = "Higher values age a wider field.")
    double radiusAtFirstLevel = 8;
    @ConfigDoc(value = "Radius of the field at the top level, in blocks.", impact = "Higher values age a wider field.")
    double radiusAtTopLevel = 16;
    @ConfigDoc(value = "Blocks above and below your feet that are searched for crops.", impact = "Higher values reach terraced fields at more cost.")
    int verticalReach = 2;
    @ConfigDoc(value = "Least time between two field searches, in milliseconds.", impact = "Lower values let a missed gesture search again sooner.")
    long searchGapMillis = 2000;
    @ConfigDoc(value = "Crops aged per tick.", impact = "Higher values finish the field sooner at more cost per tick.")
    int cropsPerTick = 32;
  }
}
