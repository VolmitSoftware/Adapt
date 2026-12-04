package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Hunter leading Discovery, third ability: Omniscience follows whatever your snare caught, however far you are. */
public final class SnareAlarm extends PairAbility<SnareAlarm.Config> {
  private static final Rgb CAUGHT = new Rgb(120, 180, 90);
  private static final int EDGE_TICKS = 30;
  private final Map<UUID, Alarm> alarms = playerState();
  private final BiConsumer<PlayerRef, LivingRef> listener = this::caught;

  public SnareAlarm(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
    setInterval(1000);
    HunterSnares.CATCH_LISTENERS.add(listener);
    requires(Omniscience.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().shownMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 2);
  }

  private void caught(PlayerRef owner, LivingRef caught) {
    if (getActiveLevel(owner) > 0 && HunterKit.level(owner, Omniscience.ID) > 0) {
      cue(caught.location(), FxCue.of(HunterPairCues.SNARE_ALARM), FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter emitter) -> {
      });
      fire(owner, caught, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef caught = use.target();
    double reach = byLevel(getConfig().reachByLevel, use.level());
    if (caught == null || !within(use.player(), caught, reach)) {
      return Outcome.MISSED;
    }
    alarms.put(use.player().uuid(), new Alarm(caught.uuid(),
        System.currentTimeMillis() + byLevel(getConfig().shownMillisByLevel, use.level()), reach));
    show(use.player(), caught);
    HunterFidelity.outline(use.player(), "snare-alarm", caught, CAUGHT,
        (int) (byLevel(getConfig().shownMillisByLevel, use.level()) / 50L));
    return Outcome.INSTANT;
  }

  @Override
  public boolean hasTickDemand() {
    return !alarms.isEmpty();
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (Map.Entry<UUID, Alarm> entry : alarms.entrySet()) {
      Alarm alarm = entry.getValue();
      PlayerRef player = AdaptApi.platform().host().player(entry.getKey());
      EntityRef caught = AdaptApi.platform().host().entity(alarm.caught());
      if (alarm.until() <= now || player == null || !player.isOnline() || caught == null || !caught.isValid()
          || caught.isDead()) {
        alarms.remove(entry.getKey(), alarm);
        continue;
      }
      AdaptApi.scheduler().runEntity(player, () -> {
        if (within(player, caught, alarm.reach())) {
          show(player, caught);
        }
      });
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    alarms.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    HunterSnares.CATCH_LISTENERS.remove(listener);
    alarms.clear();
    super.unregister();
  }

  /** A screen-edge marker toward the catch where the client draws one, else the text readout. */
  private void show(PlayerRef player, EntityRef caught) {
    MarkPort marks = MarkPort.current();
    if (!marks.renders(player) || !marks.pointer(HunterFidelity.MARKS, "snare-alarm", player, caught.location(),
        MarkPort.Pointer.SCREEN_EDGE, MarkStyle.outline(CAUGHT), EDGE_TICKS)) {
      HunterKit.readout(this, player, caught);
    }
  }

  private static boolean within(PlayerRef player, EntityRef caught, double reach) {
    return caught.location().sameWorld(player.location())
        && caught.location().distanceSquared(player.location()) <= reach * reach;
  }

  private record Alarm(UUID caught, long until, double reach) {
  }

  @ConfigDescription("Omniscience shows the direction and distance of whatever your snare caught for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the catch is shown at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the readout longer.")
    long[] shownMillisByLevel = {10_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Farthest you can be from the catch at levels 1, 2 and 3, in blocks.", impact = "Higher values keep the readout from farther away.")
    double[] reachByLevel = {64D, 128D, 256D};
  }
}
