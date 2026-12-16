package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Architect leading Crafting, third ability: Mason's Eraser works on your older placements too. A shape you placed past
 * its usual window comes straight back to your inventory, however old, up to the level's age.
 */
public final class OffcutRefund extends PairAbility<OffcutRefund.Config> {
  private final PlacedBlocks placed = new PlacedBlocks(2048);

  public OffcutRefund(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_brick_stairs"));
    requires(ArchitectDemolition.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ageMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    placed.forget(e.block());
    if (Shapes.of(e.block().type()) != null && getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    PlacedBlocks.Placement placement = placed.at(e.block());
    if (placement == null || !e.dropItems() || !placement.owner().equals(player.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    placed.forget(e.block());
    long age = System.currentTimeMillis() - placement.atMillis();
    ArchitectDemolition eraser = owned(ArchitectDemolition.ID, ArchitectDemolition.class);
    if (eraser != null && Parents.level(eraser, player) > 0 && age > getConfig().eraserWindowMillis
        && age <= byLevel(getConfig().ageMillisByLevel, getActiveLevel(player))) {
      fire(player, null, e.block().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockBreakEvent e = context(BlockBreakEvent.class);
    Shapes.Cut cut = e == null ? null : Shapes.of(e.block().type());
    if (cut == null) {
      return Outcome.MISSED;
    }
    e.setDropItems(false);
    e.setExperience(0);
    Erasing.giveBack(use.player(), e.block().type(), e.block(), Erasing.held(e.block().state()));
    cue(e.block().center(), FxCue.of(ArchitectDeclarations.Cues.CRUMBLE), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.burst(Particles.SCRAPE, 6, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your older stairs, slabs and walls come straight back to your inventory when broken.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Oldest placement refunded at levels 1, 2 and 3, in milliseconds.", impact = "Higher values refund older builds.")
    long[] ageMillisByLevel = {3_600_000L, 21_600_000L, 86_400_000L};
    @ConfigDoc(value = "Age below which Mason's Eraser handles a placement itself, in milliseconds.", impact = "Keep near Mason's Eraser's own window.")
    long eraserWindowMillis = 60_000L;
  }
}
