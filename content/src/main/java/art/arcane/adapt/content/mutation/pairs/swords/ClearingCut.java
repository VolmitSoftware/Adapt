package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.sword.SwordsMachete;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Architect, first ability: Machete's swing also cuts down your own recent placements in its sphere
 * and hands them back, as Mason's Eraser does.
 */
public final class ClearingCut extends PairAbility<ClearingCut.Config> {
  private final Map<UUID, Map<Spot, Placement>> placements = new ConcurrentHashMap<>();

  public ClearingCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_bricks"));
    requires(SwordsMachete.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().placementsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef hand = e.itemInHand();
    BlockRef block = e.block();
    if (hand == null || hand.isEmpty() || !hand.type().equals(block.state().placementItem())) {
      return;
    }
    Map<Spot, Placement> mine = placements.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    long now = System.currentTimeMillis();
    mine.values().removeIf((Placement placement) -> now - placement.at() > getConfig().freshMillis);
    if (mine.size() >= getConfig().maxTracked) {
      return;
    }
    mine.put(Spot.of(block), new Placement(block.type(), hand.copyWithAmount(1), now));
  }

  @Handle(priority = EventPriority.LOW, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) <= 0 || !placements.containsKey(e.player().uuid())) {
      return;
    }
    SwordsKit.MacheteSwing swing = SwordsKit.macheteSwing(e);
    if (swing != null) {
      fire(swing.player(), null, swing.center(), false, swing);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    placements.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    SwordsKit.MacheteSwing swing = context(SwordsKit.MacheteSwing.class);
    PlayerRef player = use.player();
    Map<Spot, Placement> mine = placements.get(player.uuid());
    if (swing == null || mine == null || mine.isEmpty()) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    List<BlockRef> cut = Cuttings.sphere(swing.center(), swing.radius(), byLevel(getConfig().placementsByLevel, use.level()),
        (BlockRef block) -> fresh(mine.get(Spot.of(block)), block, now) && block.blockInventory() == null
            && Cuttings.mayCut(this, player, block));
    if (cut.isEmpty()) {
      return Outcome.MISSED;
    }
    List<ItemRef> back = new ArrayList<>();
    for (BlockRef block : cut) {
      Placement placement = mine.remove(Spot.of(block));
      back.add(placement.item().copy());
    }
    Cuttings.each(player, cut, (BlockRef block) -> block.setType(Id.minecraft("air"), true));
    Cuttings.give(player, back, swing.center());
    cue(swing.center(), new FxCue(SwordsPairCues.CLEARING_CUT, FxArgs.builder().vector("to", player.location().add(0, 1, 0).position()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.CRIT, Math.min(10, cut.size() * 2), 0, 0, 0, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  private boolean fresh(Placement placement, BlockRef block, long now) {
    return placement != null && placement.type().equals(block.type()) && now - placement.at() <= getConfig().freshMillis;
  }

  private record Spot(UUID world, BlockPos pos) {
    static Spot of(BlockRef block) {
      return new Spot(block.world().uid(), block.pos());
    }
  }

  private record Placement(Id type, ItemRef item, long at) {
  }

  @ConfigDescription("Machete's swing cuts down your own recent placements in its sphere and gives them back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most placements one swing cuts at levels 1, 2 and 3.", impact = "Higher values clear more of a build per swing.")
    int[] placementsByLevel = {8, 16, 24};
    @ConfigDoc(value = "How long a placement counts as recent, in milliseconds.", impact = "Higher values let older placements be cut.")
    long freshMillis = 120_000L;
    @ConfigDoc(value = "Most recent placements remembered per player.", impact = "Higher values remember larger builds.")
    int maxTracked = 256;

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 750L, 500L};
    }
  }
}
