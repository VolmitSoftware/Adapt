package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.Environment;

/** Rift leading Nether, first ability: a Rift Gate channelled in the Nether takes less time and, at the top level, no Blindness. */
public final class ShortcutThroughHell extends PairAbility<ShortcutThroughHell.Config> {
  private static final Id CUE = Id.adapt("rift/shortcut_through_hell");

  private static final Rgb FLAME_RIM = new Rgb(255, 120, 30);
  private static final long BLINDNESS_AFTER_ARRIVAL_TICKS = 15L;
  private final RiftGateTimings.Watch watch = new RiftGateTimings.Watch();

  public ShortcutThroughHell(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crying_obsidian"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().channelShareByLevel, level), 0), 1);
    statLore(v, Format.duration(clearsBlindness(level) ? 0L : (BLINDNESS_AFTER_ARRIVAL_TICKS * 50L), 1), 2);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      watch.before(e.player());
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !watch.started(player) || player.world().environment() != Environment.NETHER) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    if (!RiftGateTimings.cut(player, byLevel(getConfig().channelShareByLevel, level), clearsBlindness(level), FLAME_RIM)) {
      return Outcome.MISSED;
    }
    cue(player.location(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.FLAME, 10, 0D, 0.4D, 0D, 0.4D, 0.02D));
    return Outcome.INSTANT;
  }

  private boolean clearsBlindness(int level) {
    return level >= getConfig().noBlindnessLevel;
  }

  @ConfigDescription("Rift Gate channels started in the Nether run shorter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a Nether Rift Gate channel kept at levels 1, 2 and 3.", impact = "Lower values make the channel shorter.")
    double[] channelShareByLevel = {0.75D, 0.6D, 0.5D};
    @ConfigDoc(value = "Level from which a Nether channel leaves no Blindness after arrival.", impact = "Lower values remove the Blindness sooner; 4 never removes it.")
    int noBlindnessLevel = 3;
  }
}
