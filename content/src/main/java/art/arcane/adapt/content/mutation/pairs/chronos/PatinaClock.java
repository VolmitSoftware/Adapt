package art.arcane.adapt.content.mutation.pairs.chronos;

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
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Chronos leading Architect, third ability: your time aura ages full copper blocks around you one oxidation stage at
 * a time, and a chrono bottle used on copper spends stored time to age it one stage at once.
 */
public final class PatinaClock extends AuraPulse<PatinaClock.Config> {
  private static final Id CUE = Id.adapt("chronos/patina_clock");

  public PatinaClock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("copper_block"), 5000L);
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().bottleSeconds, 0), 2);
  }

  @Override
  protected void pulse(PlayerRef player, double radius) {
    List<BlockRef> copper = AuraKit.sample(player, radius, getConfig().samples, PatinaClock::ages);
    if (!copper.isEmpty()) {
      fire(player, null, player.location(), false, new Copper(copper, false));
    }
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.isCancelled() || e.action() != InteractAction.RIGHT_CLICK_BLOCK || clicked == null || e.hand() == null
        || !ages(clicked) || AuraKit.stored(player, e.hand()) < getConfig().bottleSeconds
        || getActiveLevel(player) <= 0 || !AuraKit.bottles(player) || !UseDebounce.mayUse(e)) {
      return;
    }
    if (fire(player, null, clicked.location(), false, new Copper(List.of(clicked), true))) {
      AuraKit.spend(player, e.hand(), getConfig().bottleSeconds);
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Copper copper = context(Copper.class);
    if (copper == null) {
      return Outcome.MISSED;
    }
    double chance = copper.sure() ? 1D : byLevel(getConfig().chanceByLevel, use.level());
    boolean aged = false;
    for (BlockRef block : copper.blocks()) {
      Id next = AuraKit.nextCopperStage(block.type());
      if (next != null && ages(block) && ThreadLocalRandom.current().nextDouble() < chance
          && canBlockPlace(use.player(), block.location())) {
        block.setType(next, false);
        cue(block.location().add(0.5D, 1D, 0.5D), FxCue.of(CUE), FxPriority.TRAIL, FxKind.AESTHETIC, use.player(),
            (FxEmitter cueFx) -> cueFx
            .particle(Particles.END_ROD, 3, 0.3D, 0.1D, 0.3D, 0.01D, 0D));
        aged = true;
      }
    }
    return aged ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Full copper blocks only, so no shape or facing is lost when the type changes. */
  private static boolean ages(BlockRef block) {
    String path = block.type().path();
    return AuraKit.nextCopperStage(block.type()) != null && !path.contains("stairs") && !path.contains("slab")
        && !path.contains("door") && !path.contains("trapdoor") && !path.contains("bulb") && !path.contains("lantern")
        && !path.contains("chest") && !path.contains("golem") && !path.contains("bars") && !path.contains("chain")
        && !path.contains("torch") && !path.contains("rod");
  }

  private record Copper(List<BlockRef> blocks, boolean sure) {
  }

  @ConfigDescription("Your time aura ages copper, and a chrono bottle ages it at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance per pulse that a sampled copper block ages a stage at levels 1, 2 and 3.", impact = "Higher values weather copper faster.")
    double[] chanceByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "Stored bottle seconds one bottle use on copper costs.", impact = "Higher values make bottled aging dearer.")
    double bottleSeconds = 20D;
    @ConfigDoc(value = "Blocks sampled around you per pulse.", impact = "Higher values reach more copper but cost more work.")
    int samples = 24;
  }
}
