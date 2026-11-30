package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Brewing leading Pickaxe, first ability: drinking your own brew starts a free Quarry Sense scan that repeats while
 * the potion lasts, with no pickaxe and no sneak click.
 */
public final class ProspectorsDraught extends PairAbility<ProspectorsDraught.Config> {
  private static final int MAX_SAMPLES = 2048;
  private static final int MAX_MARKERS = 16;
  private static final int DENSE_RADIUS = 6;
  private final Map<UUID, TaskHandle> sweeps = new ConcurrentHashMap<>();

  public ProspectorsDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().everyMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().longestMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && getActiveLevel(player) > 0 && Brews.brewedBy(e.item(), player)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    TaskHandle sweep = sweeps.remove(e.player().uuid());
    if (sweep != null) {
      sweep.cancel();
    }
  }

  @Override
  public void unregister() {
    for (TaskHandle task : sweeps.values()) {
      task.cancel();
    }
    sweeps.clear();
    BlockScan.cancelAll(this);
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    long lasts = 0L;
    for (EffectInstance effect : Brews.effects(e.item())) {
      if (!effect.isInfinite() && !Brews.instant(effect.type())) {
        lasts = Math.max(lasts, effect.durationTicks() * 50L);
      }
    }
    long every = byLevel(getConfig().everyMillisByLevel, use.level());
    long span = Math.min(lasts, byLevel(getConfig().longestMillisByLevel, use.level()));
    PlayerRef player = use.player();
    int radius = radius(player);
    int everyTicks = (int) Math.max(20L, every / 50L);
    AtomicInteger scans = new AtomicInteger((int) Math.max(1L, span / every));
    TaskHandle previous = sweeps.remove(player.uuid());
    if (previous != null) {
      previous.cancel();
    }
    TaskHandle sweep = AdaptApi.scheduler().repeatEntity(player, () -> {
      if (!player.isOnline() || scans.getAndDecrement() <= 0) {
        TaskHandle done = sweeps.remove(player.uuid());
        if (done != null) {
          done.cancel();
        }
        return;
      }
      scan(player, radius, everyTicks);
    }, 0L, everyTicks, () -> sweeps.remove(player.uuid()));
    sweeps.put(player.uuid(), sweep);
    return Outcome.INSTANT;
  }

  private void scan(PlayerRef player, int radius, int markerTicks) {
    Loc origin = player.location();
    BlockScan.around(origin)
        .radius(radius)
        .denseRadius(DENSE_RADIUS)
        .maxSamples(MAX_SAMPLES)
        .maxResults(MAX_MARKERS)
        .matching(ProspectorsDraught::ore)
        .onComplete((BlockScan.Result result) -> AdaptApi.scheduler().runEntity(player, () -> {
          for (BlockScan.Match match : result.matches()) {
            PickaxeQuarrySense.showOre(this, player, new Loc(result.world(), match.x(), match.y(), match.z()),
                match.block(), PickaxeQuarrySense.oreColor(match.block()), markerTicks);
          }
        }))
        .build()
        .submit(this, player.uuid());
  }

  static boolean ore(Id type) {
    return type.path().endsWith("_ore") || "ancient_debris".equals(type.path());
  }

  private int radius(PlayerRef player) {
    PickaxeQuarrySense sense = PairAbility.owned(PickaxeQuarrySense.ID, PickaxeQuarrySense.class);
    if (sense == null || !sense.isEnabled()) {
      return getConfig().fallbackRadius;
    }
    return sense.getScanRadius(Math.max(1, Brews.parentLevel(sense, player)));
  }

  @ConfigDescription("Drinking your own brew runs free Quarry Sense scans that repeat while it lasts.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time between scans at levels 1, 2 and 3, in milliseconds.", impact = "Lower values scan more often.")
    long[] everyMillisByLevel = {20_000L, 15_000L, 10_000L};
    @ConfigDoc(value = "Longest the scans keep repeating at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep scanning longer after one drink.")
    long[] longestMillisByLevel = {60_000L, 120_000L, 180_000L};
    @ConfigDoc(value = "Scan radius when Quarry Sense is disabled, in blocks.", impact = "Higher values scan farther.")
    int fallbackRadius = 12;
  }
}
