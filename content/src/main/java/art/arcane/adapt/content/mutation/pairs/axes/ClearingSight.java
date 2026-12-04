package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryKeenEye;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import java.util.List;

/** Axes leading Discovery, first ability: felling a tree with Timberfall lights up the chests and spawners around it. */
public final class ClearingSight extends PairAbility<ClearingSight.Config> {
  public ClearingSight(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
    requires(Timberfall.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().glowMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    if (e.protectionProbe() || !Timberfall.fells(origin) || !AxeFelling.isWood(origin.type())
        || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, origin.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc stump = use.at();
    PlayerRef player = use.player();
    if (stump == null) {
      return Outcome.MISSED;
    }
    List<BlockRef> found = KeenEyeScan.within(player, stump, byLevel(getConfig().rangeByLevel, use.level()),
        Math.min(KeenEyeScan.HARD_MAX_HIGHLIGHTS, getConfig().maxHighlights), KeenEyeScan::isTarget);
    if (found.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = (int) (byLevel(getConfig().glowMillisByLevel, use.level()) / 50L);
    if (MarkPort.current().renders(player)) {
      double range = byLevel(getConfig().rangeByLevel, use.level());
      AxesKit.cue(this, stump, AxesDeclarations.CUE_CLEARING_RING, FxArgs.builder().number("radius", range).build(),
          FxPriority.GAMEPLAY, player, () -> {
          });
      for (BlockRef block : found) {
        int delay = Math.max(1, (int) Math.round(Math.sqrt(block.location().distanceSquared(stump)) / 2D));
        AdaptApi.scheduler().runEntity(player, () -> KeenEyeScan.glimmer(this, player, block,
            KeenEyeScan.isSpawner(block.type()) ? DiscoveryKeenEye.SPAWNER_COLOR : DiscoveryKeenEye.CHEST_COLOR, ticks), delay);
      }
      return Outcome.INSTANT;
    }
    for (BlockRef block : found) {
      KeenEyeScan.glimmer(this, player, block,
          KeenEyeScan.isSpawner(block.type()) ? DiscoveryKeenEye.SPAWNER_COLOR : DiscoveryKeenEye.CHEST_COLOR, ticks);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Felling a tree with Timberfall makes the chests and spawners near the stump glow for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the stump searched at levels 1, 2 and 3.", impact = "Higher values find farther containers, at more cost per fell.")
    double[] rangeByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "How long the glow lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to look.")
    long[] glowMillisByLevel = {5_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "Most blocks lit per fell, at most Keen Eye's own limit.", impact = "Higher values light more of a crowded area.")
    int maxHighlights = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 20_000L, 15_000L};
    }
  }
}
