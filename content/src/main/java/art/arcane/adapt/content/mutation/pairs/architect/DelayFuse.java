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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Architect leading Chronos, second ability: using a Redstone Remote with a clock in the off hand sends its pulse later
 * instead of now; at the top level the pulse repeats for a short run.
 */
public final class DelayFuse extends PairAbility<DelayFuse.Config> {
  private static final Id CLOCK = Id.minecraft("clock");

  public DelayFuse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone_torch"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().delayMillisByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().repeatsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if ((e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || e.hand() != Hand.MAIN_HAND || getActiveLevel(player) <= 0
        || !CLOCK.equals(player.inventory().offHand().type()) || Remotes.target(player.inventory().mainHand()) == null) {
      return;
    }
    e.setUseItem(UseResult.DENY);
    e.setUseBlock(UseResult.DENY);
    fire(player, null, player.location(), false, player.inventory().mainHand().copy());
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemRef remote = context(ItemRef.class);
    if (remote == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int delay = (int) (byLevel(getConfig().delayMillisByLevel, use.level()) / 50L);
    int every = (int) (getConfig().repeatEveryMillis / 50L);
    int pulses = 1 + byLevel(getConfig().repeatsByLevel, use.level());
    for (int pulse = 0; pulse < pulses; pulse++) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isOnline()) {
          Remotes.pulse(player, remote);
        }
      }, Math.max(1, delay + (pulse * every)));
    }
    cue(player.location(), FxCue.of(ArchitectDeclarations.Cues.FUSE), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player,
        (FxEmitter fallback) -> fallback.sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.6F, 1.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Redstone Remote used with a clock in the off hand pulses later, and at the top level repeats.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Delay before the pulse at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give a longer fuse.")
    long[] delayMillisByLevel = {5_000L, 10_000L, 20_000L};
    @ConfigDoc(value = "Extra pulses after the first at levels 1, 2 and 3.", impact = "Higher values keep a machine running longer.")
    int[] repeatsByLevel = {0, 0, 5};
    @ConfigDoc(value = "Time between repeated pulses, in milliseconds.", impact = "Lower values pulse faster.")
    long repeatEveryMillis = 2_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
