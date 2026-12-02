package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.architect.ArchitectBlockMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Nether, first ability: Magic Foundation over lava lays smooth basalt drawn from the lava itself, at
 * no cost to its budget, and you never catch fire standing on it. It melts back after you step off.
 */
public final class LavaFooting extends PairAbility<LavaFooting.Config> {
  private static final Id SURFACE = Id.adapt("architect/lava_footing");
  private static final int SURFACE_TICKS = 40;
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id BASALT = Id.minecraft("smooth_basalt");
  private final ArchitectBlockMarks basalt = new ArchitectBlockMarks();
  private final Map<UUID, Integer> laid = playerState();
  private Subscription resetKey = Subscription.NONE;

  public LavaFooting(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("smooth_basalt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    resetKey = BindingRoute.on(this, ArchitectDeclarations.BIND_FOUNDATION, (PlayerRef player) -> laid.remove(player.uuid()));
  }

  @Override
  public void unregister() {
    resetKey.cancel();
    resetKey = Subscription.NONE;
    for (BlockRef block : basalt.clear()) {
      if (BASALT.equals(block.type())) {
        block.setType(LAVA, true);
      }
    }
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking() && BindingRoute.vanilla(e.player(), ArchitectDeclarations.BIND_FOUNDATION)) {
      laid.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef under = Footing.under(player);
    if (basalt.contains(under)) {
      player.setFireTicks(0);
      return;
    }
    if (ArchitectFoundation.holding(player) && LAVA.equals(under.type()) && Footing.using(player)) {
      fire(player, null, under.center(), false, under);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    if (basalt.contains(e.block())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    for (BlockRef block : e.blocks()) {
      if (basalt.contains(block)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    basalt.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    basalt.spare(e.blocks());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef lava = context(BlockRef.class);
    PlayerRef player = use.player();
    int used = laid.getOrDefault(player.uuid(), 0);
    if (lava == null || !LAVA.equals(lava.type()) || used >= byLevel(getConfig().blocksByLevel, use.level())
        || !canBlockPlace(player, lava.location())) {
      return Outcome.MISSED;
    }
    SurfacePort surfaces = SurfacePort.current();
    if (surfaces.available() && surfaces.grant(player, new SurfaceSpec(SURFACE, SurfaceSpec.Medium.LAVA, 1.5D,
        SURFACE_TICKS)).isPresent()) {
      laid.put(player.uuid(), used + 1);
      cue(lava.center(), FxCue.of(ArchitectDeclarations.Cues.BASALT_CRUST), FxPriority.TRAIL, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.sound(Sounds.BLOCK_BASALT_BREAK, 0.6F, 1.2F));
      return Outcome.INSTANT;
    }
    lava.setType(BASALT, false);
    basalt.add(lava);
    laid.put(player.uuid(), used + 1);
    melt(player, lava);
    fx(lava.center(), FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .burst(Particles.SMOKE, 4, 0.3D)
        .sound(Sounds.BLOCK_BASALT_BREAK, 0.6F, 1.2F);
    return Outcome.INSTANT;
  }

  /** Melts the basalt back to lava once nobody stands on it, checking again later while someone does. */
  private void melt(PlayerRef player, BlockRef block) {
    AdaptApi.scheduler().runAt(block.location(), () -> {
      if (!basalt.contains(block)) {
        return;
      }
      if (player.isOnline() && player.world().equals(block.world())
          && Footing.under(player).equals(block)) {
        melt(player, block);
        return;
      }
      basalt.remove(block);
      if (BASALT.equals(block.type())) {
        block.setType(LAVA, true);
      }
    }, (int) (getConfig().meltMillis / 50L));
  }

  @ConfigDescription("Magic Foundation over lava lays smooth basalt that melts back after you step off.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most basalt blocks laid per foundation use at levels 1, 2 and 3.", impact = "Higher values cross wider lava.")
    int[] blocksByLevel = {8, 16, 24};
    @ConfigDoc(value = "How long after you step off the basalt melts back, in milliseconds.", impact = "Higher values keep the path longer.")
    long meltMillis = 20_000L;
  }
}
