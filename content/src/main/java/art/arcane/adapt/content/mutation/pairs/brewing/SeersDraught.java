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
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Brewing leading Discovery, first ability: while a Night Vision brew of yours runs, nearby ores show through stone in
 * their own color, and chests and spawners show as Keen Eye shows them, from farther away. Keen Eye's own scan keeps
 * its range, so this runs its own small scan every few seconds.
 */
public final class SeersDraught extends PairAbility<SeersDraught.Config> {
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");
  private static final Set<String> KEEN = Set.of("chest", "trapped_chest", "barrel", "spawner", "trial_spawner");
  private static final int MAX_SAMPLES = 2048;
  private static final int MAX_MARKERS = 24;
  private static final int EVERY_TICKS = 60;
  private final Map<UUID, TaskHandle> sights = new ConcurrentHashMap<>();

  public SeersDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().keenRangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().oreRangeByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && getActiveLevel(player) > 0 && Brews.brewedBy(e.item(), player)
        && Brews.carries(Brews.effects(e.item()), List.of(NIGHT_VISION))) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    TaskHandle sight = sights.remove(e.player().uuid());
    if (sight != null) {
      sight.cancel();
    }
  }

  @Override
  public void unregister() {
    for (TaskHandle task : sights.values()) {
      task.cancel();
    }
    sights.clear();
    BlockScan.cancelAll(this);
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int ticks = 0;
    for (EffectInstance effect : Brews.effects(e.item())) {
      if (NIGHT_VISION.equals(effect.type())) {
        ticks = Math.max(ticks, effect.durationTicks());
      }
    }
    PlayerRef player = use.player();
    int oreRange = (int) byLevel(getConfig().oreRangeByLevel, use.level());
    int keenRange = (int) byLevel(getConfig().keenRangeByLevel, use.level());
    AtomicInteger scans = new AtomicInteger(Math.max(1, Math.min(ticks, getConfig().longestTicks) / EVERY_TICKS));
    TaskHandle previous = sights.remove(player.uuid());
    if (previous != null) {
      previous.cancel();
    }
    TaskHandle sight = AdaptApi.scheduler().repeatEntity(player, () -> {
      if (!player.isOnline() || scans.getAndDecrement() <= 0) {
        TaskHandle done = sights.remove(player.uuid());
        if (done != null) {
          done.cancel();
        }
        return;
      }
      scan(player, oreRange, keenRange);
    }, 0L, EVERY_TICKS, () -> sights.remove(player.uuid()));
    sights.put(player.uuid(), sight);
    return Outcome.INSTANT;
  }

  private void scan(PlayerRef player, int oreRange, int keenRange) {
    Loc origin = player.location();
    BlockScan.around(origin)
        .radius(oreRange)
        .denseRadius(oreRange)
        .maxSamples(MAX_SAMPLES)
        .maxResults(MAX_MARKERS)
        .matching(ProspectorsDraught::ore)
        .onComplete((BlockScan.Result result) -> AdaptApi.scheduler().runEntity(player, () -> {
          for (BlockScan.Match match : result.matches()) {
            show(player, new Loc(result.world(), match.x(), match.y(), match.z()), match.block());
          }
        }))
        .build()
        .submit(this, player.uuid());
    double keenSquared = (double) keenRange * keenRange;
    int chunks = (keenRange >> 4) + 1;
    int shown = 0;
    for (int cx = origin.chunkX() - chunks; cx <= origin.chunkX() + chunks && shown < MAX_MARKERS; cx++) {
      for (int cz = origin.chunkZ() - chunks; cz <= origin.chunkZ() + chunks && shown < MAX_MARKERS; cz++) {
        for (BlockRef block : origin.world().blockEntities(cx, cz)) {
          if (KEEN.contains(block.type().path()) && block.center().distanceSquared(origin) <= keenSquared) {
            show(player, block.location(), block.type());
            shown++;
          }
        }
      }
    }
  }

  private void show(PlayerRef player, Loc at, Id block) {
    PickaxeQuarrySense.showOre(this, player, at, block, PickaxeQuarrySense.oreColor(block), EVERY_TICKS + 10);
  }

  @ConfigDescription("Your Night Vision brew shows ores through stone and chests and spawners from farther away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far chests and spawners show at levels 1, 2 and 3, in blocks.", impact = "Higher values spot loot farther away.")
    double[] keenRangeByLevel = {12D, 16D, 24D};
    @ConfigDoc(value = "How far ores show at levels 1, 2 and 3, in blocks.", impact = "Higher values show more ore.")
    double[] oreRangeByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Longest the sight keeps scanning after one drink, in ticks.", impact = "Higher values scan longer.")
    int longestTicks = 3600;
  }
}
