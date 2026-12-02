package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Architect leading Seaborne, third ability: an Elevator ride through water ends with a full air bar, so an
 * underwater column of elevators is a safe way up and down.
 */
public final class SeaElevator extends PairAbility<SeaElevator.Config> {
  private static final Id NOTE_BLOCK = Id.minecraft("note_block");

  public SeaElevator(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().waterByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    Loc from = e.from();
    Loc to = e.to();
    if (e.cause() != TeleportCause.PLUGIN || to == null || !from.sameWorld(to) || from.blockX() != to.blockX()
        || from.blockZ() != to.blockZ() || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef below = to.world().blockAt(to).relative(BlockFace.DOWN);
    int span = Math.abs(to.blockY() - from.blockY());
    if (NOTE_BLOCK.equals(below.type()) && span <= byLevel(getConfig().waterByLevel, getActiveLevel(player))
        && (to.world().blockAt(to).isLiquid() || from.world().blockAt(from).isLiquid())) {
      AdaptApi.scheduler().runEntity(player, () -> fire(player, null, to, false), 1);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    player.setRemainingAir(player.maximumAir());
    cue(player.location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.BUBBLE_SHAFT), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.BUBBLE, 10, 0.5D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Elevator rides through water end with a full air bar.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest water ride that refills your air at levels 1, 2 and 3, in blocks.", impact = "Higher values refill air on longer rides.")
    int[] waterByLevel = {16, 24, 32};
  }
}
