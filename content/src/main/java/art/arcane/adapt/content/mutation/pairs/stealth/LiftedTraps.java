package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Architect, second ability: traps Trap Sense outlines while you sneak can be taken apart as Mason's
 * Eraser takes back blocks you placed: the trap's item comes back to you, quietly, a few traps per sneak.
 */
public final class LiftedTraps extends PairAbility<LiftedTraps.Config> {
  private static final long SCAN_MILLIS = 600L;
  private static final int SCAN_RADIUS = 6;
  private static final int MARK_TICKS = 16;
  private static final Rgb LAST_LIFT = new Rgb(232, 120, 60);
  private final Map<UUID, Integer> lifted = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nextScan = new ConcurrentHashMap<>();

  public LiftedTraps(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lever"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().trapsPerSneakByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isSneaking()) {
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextScan.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    nextScan.put(player.uuid(), now + SCAN_MILLIS);
    int left = byLevel(getConfig().trapsPerSneakByLevel, level) - lifted.getOrDefault(player.uuid(), 0);
    if (left > 0) {
      TrapLift.outline(this, getId().toString(), player, SCAN_RADIUS, (BlockRef block) -> trap(player, block),
          left == 1 ? LAST_LIFT : TrapLift.LIFTABLE, MARK_TICKS);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    lifted.remove(e.player().uuid());
    if (!e.isSneaking()) {
      MarkPort.current().clearViewer(getId().toString(), e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.isCancelled() || e.protectionProbe() || level <= 0 || !player.isSneaking() || !trap(player, e.block())
        || lifted.getOrDefault(player.uuid(), 0) >= byLevel(getConfig().trapsPerSneakByLevel, level)) {
      return;
    }
    if (fire(player, null, e.block().center(), false, e.block())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lifted.remove(e.player().uuid());
    nextScan.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    if (block == null || !trap(use.player(), block) || !TrapLift.mayLift(this, use.player(), block)) {
      return Outcome.MISSED;
    }
    lifted.merge(use.player().uuid(), 1, Integer::sum);
    MarkPort.current().clearViewerKey(getId().toString(), block.x() + ":" + block.y() + ":" + block.z(),
        use.player().uuid());
    cue(block.center(), FxCue.of(StealthDeclarations.cue("pry")), FxPriority.TRAIL, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> {
        });
    TrapLift.lift(use.player(), block);
    return Outcome.INSTANT;
  }

  private static boolean trap(PlayerRef player, BlockRef block) {
    Id type = block.type();
    return TrapLift.wireOrPlate(type) || TrapLift.sculk(type, player.inventory().mainHand())
        || (TrapLift.CHESTS.contains(type.path()) && TrapLift.empty(block));
  }

  @Override
  public void unregister() {
    lifted.clear();
    nextScan.clear();
    MarkPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  @ConfigDescription("Outlined traps you break while sneaking come back to you as items, a few per sneak.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Traps you can lift per sneak at levels 1, 2 and 3.", impact = "Higher values clear bigger trap fields.")
    int[] trapsPerSneakByLevel = {2, 4, 6};
  }
}
