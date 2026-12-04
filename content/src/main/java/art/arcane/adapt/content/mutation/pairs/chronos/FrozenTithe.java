package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.tragoul.TragoulDrain;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;

/** Chronos leading Trag'Oul, second ability: mobs pinned in your field are drained into your health every second. */
public final class FrozenTithe extends PairAbility<FrozenTithe.Config> {
  private static final int PULSE_TICKS = 20;
  private static final Rgb THREAD = new Rgb(170, 30, 40);

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, this::opened);
  private final TragoulDrain drain = new TragoulDrain(this, (PlayerRef player, double healed) -> {
  });

  public FrozenTithe(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(ChronosStasisField.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainPerSecondByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().maxMobsByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    drain.stop();
    super.unregister();
  }

  private void opened(StasisKit.Field field) {
    if (field == null) {
      return;
    }
    TaskHandle task = AdaptApi.scheduler().repeatAt(field.center(), () -> pulse(field), PULSE_TICKS, PULSE_TICKS);
    field.onEnd(task::cancel);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  private void pulse(StasisKit.Field field) {
    PlayerRef owner = AdaptApi.platform().host().player(field.owner());
    int level = owner == null || field.ended() ? 0 : getActiveLevel(owner);
    if (level <= 0) {
      return;
    }
    List<LivingRef> pinned = new ArrayList<>();
    for (LivingRef living : StasisKit.pinned(this, field, StasisKit.MAX_PINNED)) {
      if (pinned.size() >= byLevel(getConfig().maxMobsByLevel, level)) {
        break;
      }
      if (!Mutations.farmed(owner, living) && canPVE(owner, living.location())) {
        pinned.add(living);
      }
    }
    if (!pinned.isEmpty()) {
      fire(owner, pinned.getFirst(), pinned.getFirst().location(), false, new Tithe(pinned));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Tithe tithe = context(Tithe.class);
    if (tithe == null) {
      return Outcome.MISSED;
    }
    double amount = byLevel(getConfig().drainPerSecondByLevel, use.level());
    boolean any = false;
    PlayerRef player = use.player();
    for (LivingRef living : tithe.pinned()) {
      boolean drained = drain.drain(player, living, amount);
      any |= drained;
      if (drained) {
        ChronosFidelity.line(player, "frozen-tithe-" + living.uuid(), living.location().add(0D, living.height() * 0.5D, 0D),
            player.location().add(0D, player.height() * 0.5D, 0D), THREAD, PULSE_TICKS - 4);
      }
    }
    return any ? Outcome.INSTANT : Outcome.MISSED;
  }

  private record Tithe(List<LivingRef> pinned) {
  }

  @ConfigDescription("Mobs pinned in your stasis field are drained into your health every second.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health drained from each pinned mob every second at levels 1, 2 and 3.", impact = "Higher values heal you faster.")
    double[] drainPerSecondByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most pinned mobs drained at once at levels 1, 2 and 3.", impact = "Higher values drain more of a crowd.")
    int[] maxMobsByLevel = {3, 4, 5};
  }
}
