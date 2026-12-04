package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Enchanting, second ability: once Magic Foundation's budget runs out and leaves you over the drop,
 * it keeps laying its glass by burning lapis lazuli from your inventory.
 */
public final class LapisFooting extends PairAbility<LapisFooting.Config> {
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");
  private final ArchitectTemporaryBlocks glass;
  private final Map<UUID, Integer> laid = playerState();

  public LapisFooting(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
    requires(ArchitectFoundation.ID);
    glass = new ArchitectTemporaryBlocks(this, "architect-lapis-footing", ArchitectDeclarations.RUNE, (BlockRef block) -> {
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerLapisByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    glass.recoverLoadedChunks();
  }

  @Override
  public void unregister() {
    glass.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (ArchitectFoundation.holding(player) && !player.isOnGround() && getActiveLevel(player) > 0 && Footing.using(player)
        && Footing.under(player).isAir() && (laid.getOrDefault(player.uuid(), 0) > 0 || player.inventory().contains(LAPIS, 1))) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    glass.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    glass.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    glass.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    glass.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ChunkEvent e) {
    glass.on(e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int left = laid.getOrDefault(player.uuid(), 0);
    if (left <= 0) {
      if (!player.inventory().contains(LAPIS, 1)) {
        return Outcome.MISSED;
      }
      player.inventory().removeItem(LAPIS, 1);
      left = byLevel(getConfig().blocksPerLapisByLevel, use.level());
    }
    if (!glass.raise(player, Footing.under(player), (int) (getConfig().lastsMillis / 50L))) {
      laid.put(player.uuid(), left);
      return Outcome.MISSED;
    }
    laid.put(player.uuid(), left - 1);
    cue(Footing.under(player).center(), FxCue.of(ArchitectDeclarations.Cues.LAPIS_FEED), FxPriority.TRAIL, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> fallback.burst(Particles.ENCHANT, 4, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Magic Foundation keeps laying glass past its budget by burning lapis.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra glass blocks per lapis at levels 1, 2 and 3.", impact = "Higher values stretch each lapis further.")
    int[] blocksPerLapisByLevel = {8, 12, 16};
    @ConfigDoc(value = "How long each extra glass block stands, in milliseconds.", impact = "Higher values keep the path longer.")
    long lastsMillis = 10_000L;
  }
}
