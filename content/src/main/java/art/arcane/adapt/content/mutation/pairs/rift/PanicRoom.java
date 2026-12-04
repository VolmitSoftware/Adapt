package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Rift leading Architect, third ability: a Void Skin save walls you into a box of Magic Foundation's tinted glass
 * where you land, taken down after a few seconds.
 */
public final class PanicRoom extends PairAbility<PanicRoom.Config> {
  private static final Id CUE = Id.adapt("rift/panic_room");

  private final ArchitectTemporaryBlocks glass = new ArchitectTemporaryBlocks(this, "rift-panic-room",
      (BlockRef block) -> shatter(block));

  private static final int GROW_TICKS = 3;

  private void shatter(BlockRef block) {
    if (ArchitectDeclarations.registered()) {
      RiftFidelity.tear(this, block.center(), null);
    }
    RiftCues.play(this, block.center(), RiftCues.GLASS_SHATTER, FxPriority.TRAIL, FxKind.AESTHETIC, null,
        (FxEmitter cueFx) -> cueFx
        .burst(Particles.ASH, 4, 0.2D)
        .sound(Sounds.BLOCK_DEEPSLATE_BREAK, 0.6F, 1.0F));
  }

  public PanicRoom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_pane"));
    requires(RiftVoidSkin.ID);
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

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50L, 1), 1);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && RiftMoves.isVoidSave(e)) {
      fire(player, null, e.to(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef feet = e.to().world().blockAt(e.to());
    int ticks = Math.max(1, byLevel(getConfig().holdTicksByLevel, use.level()));
    boolean grown = ArchitectDeclarations.registered();
    int raised = 0;
    for (int dy = 0; dy <= 2; dy++) {
      int delay = grown ? dy * GROW_TICKS : 0;
      if (delay > 0) {
        int layer = dy;
        AdaptApi.scheduler().runAt(feet.location(), () -> raiseLayer(player, feet, layer, ticks - delay), delay);
        continue;
      }
      raised += raiseLayer(player, feet, dy, ticks);
    }
    if (raised == 0) {
      return Outcome.MISSED;
    }
    cue(feet.center(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> {
      cueFx.sound(Sounds.BLOCK_DEEPSLATE_PLACE, 0.7F, 0.9F);
      RiftCues.ringRig(this, feet.center(), player, 0.4D, 1.4D);
    });
    return Outcome.INSTANT;
  }

  /** One ring of the shell; the box grows from the floor up where the foundation is a real block. */
  private int raiseLayer(PlayerRef player, BlockRef feet, int dy, int ticks) {
    int raised = 0;
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        boolean inside = dx == 0 && dz == 0 && dy < 2;
        if (!inside && glass.raise(player, feet.relative(dx, dy, dz), Math.max(1, ticks))) {
          raised++;
        }
      }
    }
    return raised;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    glass.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    glass.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    glass.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    glass.spare(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    glass.on(e);
  }

  @ConfigDescription("A Void Skin save walls you into a box of tinted glass where you land, for a few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the glass box stands, in ticks, at levels 1, 2 and 3.", impact = "Higher values give more time to drink or eat before the box opens.")
    int[] holdTicksByLevel = {60, 80, 100};
  }
}
