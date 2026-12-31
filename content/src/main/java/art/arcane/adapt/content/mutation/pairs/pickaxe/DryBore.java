package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Pickaxes leading Seaborne, first ability: Tunnel Bore under water clears the water out of each face it cuts and
 * keeps it clear for a while, so a sea floor tunnel holds air; the sea comes back when the hold ends.
 */
public final class DryBore extends PairAbility<DryBore.Config> {
  private static final Id WATER = Id.minecraft("water");
  private static final Id AIR = Id.minecraft("air");
  private static final double MEMBRANE_RADIUS = 0.5D;
  private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};

  public DryBore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sponge"));
    requires(PickaxeSignals.TUNNEL_BORE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50L, 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !PickaxeSignals.boreBreak(e) || !wet(e.block())) {
      return;
    }
    Loc cell = e.block().location();
    PickaxeSignals.afterBore(player, () -> fire(player, null, cell, false));
  }

  @Override
  public Outcome run(BlockUse use) {
    if (use.at() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef cell = player.world().blockAt(use.at());
    if (!canBlockBreak(player, cell.location()) || !ProtectionProbes.attemptBlockBreakProbe(player, cell)) {
      return Outcome.MISSED;
    }
    int hold = byLevel(getConfig().holdTicksByLevel, use.level());
    if (ExcavationDeclarations.DRY_AIR.place(cell, hold)) {
      hold(player, cell, hold);
      return Outcome.INSTANT;
    }
    int pulses = Math.max(1, byLevel(getConfig().holdTicksByLevel, use.level()) / 20);
    for (int pulse = 0; pulse <= pulses; pulse++) {
      AdaptApi.scheduler().runAt(cell.location(), () -> keepDry(player, cell), 1L + (pulse * 20L));
    }
    cue(cell.center(), new FxCue(PickaxesDeclarations.CUE_BORE_BUBBLES, FxArgs.EMPTY), FxPriority.TRAIL, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> fallback.particle(Particles.BUBBLE, 6, 0, 0, 0, 0.4D, 0.02D));
    return Outcome.INSTANT;
  }

  /**
   * The cut face held by a fluid-proof cell: a membrane field stands at the opening while it lasts, and the sea pours
   * back in when the cell lets go.
   */
  private void hold(PlayerRef player, BlockRef cell, int ticks) {
    FieldPort.current().open(cell.center(), FieldSpec.builder(AdaptIds.EntityStyles.TIDE_DOME, MEMBRANE_RADIUS)
        .shape(FieldSpec.Shape.BOX, 1.0D).lifetimeTicks(ticks).owner(player).displacesFluid()
        .args(FxArgs.builder().id("look", AdaptIds.Cues.PICKAXE_DRY_MEMBRANE).build()).build());
    cue(cell.center(), FxCue.of(PickaxesDeclarations.CUE_DRY_HOLD), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.BUBBLE, 6, 0, 0, 0, 0.4D, 0.02D));
    AdaptApi.scheduler().runAt(cell.location(), () -> cue(cell.center(), FxCue.of(PickaxesDeclarations.CUE_DRY_RELEASE),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
        }), ticks);
  }

  private static boolean wet(BlockRef block) {
    for (BlockFace face : FACES) {
      if (WATER.equals(block.relative(face).type())) {
        return true;
      }
    }
    return false;
  }

  /** The hold outlasts a logout, but not the loss of the ability. */
  private void keepDry(PlayerRef player, BlockRef cell) {
    if (player.isOnline() && getActiveLevel(player) <= 0) {
      return;
    }
    if (WATER.equals(cell.type()) || cell.isAir()) {
      cell.setType(AIR, false);
    }
  }

  @ConfigDescription("Tunnel Bore under water keeps the water out of the faces it cuts for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks each cut face is kept clear of water at levels 1, 2 and 3.", impact = "Higher values keep the tunnel dry longer.")
    int[] holdTicksByLevel = {400, 800, 1200};
  }
}
