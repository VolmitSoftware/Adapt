package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;

/**
 * Swords leading Discovery, second ability: Whetstone Ritual at a grindstone inside a generated structure sharpens
 * one step higher and lasts longer than at home.
 */
public final class RuinWhetstone extends PairAbility<RuinWhetstone.Config> {
  public RuinWhetstone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("grindstone"));
    requires(SwordsWhetstoneRitual.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().durationMillisByLevel, level), 1), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !Honing.grindstoneClick(e)) {
      return;
    }
    SwordsWhetstoneRitual ritual = Honing.ritual();
    if (ritual != null && Honing.justSharpened(ritual, player) && inStructure(e.clickedBlock())) {
      fire(player, null, e.clickedBlock().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    SwordsWhetstoneRitual ritual = Honing.ritual();
    if (ritual == null || context(PlayerInteractEvent.class) == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int ritualTicks = ritual.getBuffDurationTicks(Honing.ritualLevel(player));
    int ticks = (int) Math.max(ritualTicks, byLevel(getConfig().durationMillisByLevel, use.level()) / 50L);
    Honing.sharpen(ritual, player, Honing.steps(ritual, player) + 1, ticks, 0L);
    cue(player.location().add(0, 1, 0), FxCue.of(SwordsPairCues.RUIN_WHETSTONE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.ENCHANT, 16, 0, 0, 0, 0.6D, 0.2D));
    return Outcome.INSTANT;
  }

  /** Whether {@code block} stands inside the bounds of a structure that generated around its chunk. */
  static boolean inStructure(BlockRef block) {
    Vec3 at = block.center().position();
    for (GeneratedStructure structure : block.world().structuresAt(block.x() >> 4, block.z() >> 4)) {
      if (structure.bounds().contains(at)) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Whetstone Ritual at a grindstone inside a structure sharpens one step higher and lasts longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a ruin sharpening lasts at levels 1, 2 and 3, in milliseconds; never shorter than the ritual's own.", impact = "Higher values keep the extra edge longer.")
    long[] durationMillisByLevel = {60_000L, 120_000L, 180_000L};
  }
}
