package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBlockMarks;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Kinetics, third ability: for a few seconds after a landed mace smash, the blocks you place are
 * braced, and explosions and pistons cannot move them for a while, as with Magic Foundation.
 */
public final class BracedBlock extends PairAbility<BracedBlock.Config> {
  private final ArchitectBlockMarks braced = new ArchitectBlockMarks();
  private final Map<UUID, Window> windows = playerState();

  /** The brace window a smash opened: when it ends and how many blocks it still braces. */
  record Window(long untilMillis, int left) {
  }

  public BracedBlock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().bracedMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (e.entity() instanceof PlayerRef player && KineticsWindburst.smashLands(e.originalResult(), e.result())
        && getActiveLevel(player) > 0) {
      windows.put(player.uuid(), new Window(System.currentTimeMillis() + getConfig().windowMillis,
          byLevel(getConfig().blocksByLevel, getActiveLevel(player))));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    Window window = windows.get(player.uuid());
    if (window != null && window.untilMillis() >= System.currentTimeMillis() && window.left() > 0) {
      fire(player, null, e.block().center(), false, e.block());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    braced.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    braced.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    for (BlockRef block : e.blocks()) {
      if (braced.contains(block)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    PlayerRef player = use.player();
    Window window = windows.get(player.uuid());
    if (block == null || window == null || window.left() <= 0) {
      return Outcome.MISSED;
    }
    windows.put(player.uuid(), new Window(window.untilMillis(), window.left() - 1));
    braced.add(block, System.currentTimeMillis() + byLevel(getConfig().bracedMillisByLevel, use.level()));
    cue(block.center(), FxCue.of(ArchitectDeclarations.Cues.STRAP_FADE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.WAX_ON, 6, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Blocks you place just after a mace smash cannot be blown up or pushed for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks braced after a smash at levels 1, 2 and 3.", impact = "Higher values brace more of a wall.")
    int[] blocksByLevel = {2, 3, 4};
    @ConfigDoc(value = "How long a braced block holds at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep blocks braced longer.")
    long[] bracedMillisByLevel = {20_000L, 30_000L, 40_000L};
    @ConfigDoc(value = "How long after a smash placed blocks are braced, in milliseconds.", impact = "Higher values give more time to build.")
    long windowMillis = 3_000L;
  }
}
