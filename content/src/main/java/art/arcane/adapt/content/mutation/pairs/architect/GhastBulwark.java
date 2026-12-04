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
import art.arcane.adapt.content.adaptation.nether.NetherBlastWard;
import art.arcane.adapt.content.adaptation.nether.NetherGhastWard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Nether, third ability: when Ghast Ward softens a fireball aimed at you, the blocks you place in the
 * next two seconds set blast proof for a while, so you can wall off the ghast.
 */
public final class GhastBulwark extends PairAbility<GhastBulwark.Config> {
  private final ArchitectBlockMarks proof = new ArchitectBlockMarks();
  private final Map<UUID, Window> windows = playerState();

  /** The window a softened fireball opened: when it ends and how many blocks it still sets. */
  record Window(long untilMillis, int left) {
  }

  public GhastBulwark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ghast_tear"));
    requires(NetherGhastWard.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().proofMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && NetherBlastWard.isGhastFireball(e.damager()) && getActiveLevel(player) > 0) {
      NetherGhastWard ward = owned(NetherGhastWard.ID, NetherGhastWard.class);
      if (ward != null && Parents.level(ward, player) > 0) {
        windows.put(player.uuid(), new Window(System.currentTimeMillis() + getConfig().windowMillis,
            byLevel(getConfig().blocksByLevel, getActiveLevel(player))));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    Window window = windows.get(e.player().uuid());
    if (window != null && window.left() > 0 && window.untilMillis() >= System.currentTimeMillis()) {
      fire(e.player(), null, e.block().center(), false, e.block());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    proof.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    proof.spare(e.blocks());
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
    proof.add(block, System.currentTimeMillis() + byLevel(getConfig().proofMillisByLevel, use.level()));
    cue(block.center(), FxCue.of(ArchitectDeclarations.Cues.WARD_OVERLAY), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.WHITE_ASH, 6, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Blocks you place right after Ghast Ward softens a fireball are blast proof for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks set blast proof per fireball at levels 1, 2 and 3.", impact = "Higher values wall off more.")
    int[] blocksByLevel = {4, 6, 9};
    @ConfigDoc(value = "How long the blocks stay blast proof at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the wall up longer.")
    long[] proofMillisByLevel = {10_000L, 15_000L, 20_000L};
    @ConfigDoc(value = "How long after the fireball your placements count, in milliseconds.", impact = "Higher values leave more time to build.")
    long windowMillis = 2_000L;
  }
}
