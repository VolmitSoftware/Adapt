package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.content.adaptation.brewing.PotionOrigin;
import art.arcane.adapt.content.adaptation.brewing.PotionRecord;
import art.arcane.adapt.content.adaptation.chronos.ChronosEffectStretch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RunningUse;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Brewing, first ability: while you sprint or slide on the ground, effects that came from potions run
 * down at a fraction of the normal rate, and drinking a potion does not stop the sprint. Beacon, conduit and adaptation
 * effects are never held back.
 */
public final class RunningDose extends PairAbility<RunningDose.Config> {
  private static final Id CUE = Id.adapt("agility/running_dose");
  private static final Id POTION = Id.minecraft("potion");
  private static final int PASS_TICKS = 20;
  private static final long PASS_MILLIS = PASS_TICKS * 50L;
  private static final int KEEP_SPRINT_TICKS = 40;
  private final RunningUse runs = new RunningUse(playerState());
  private final Map<UUID, Boolean> drinking = playerState();

  public RunningDose(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
    setInterval(PASS_MILLIS);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    double rate = byLevel(getConfig().rateByLevel, level);
    statLore(v, Format.f(1D / rate, 1) + "x", 1);
    statLore(v, Format.pc(rate, 0), 2);
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> hold(player));
      }
    }
  }

  /** Whether {@code player} is running on the ground under their own power: not in water, a cart or a boat. */
  private static boolean running(PlayerRef player) {
    return (player.isSprinting() || AgilityMoves.sliding(player)) && player.isOnGround() && player.vehicle() == null
        && !player.isInWater();
  }

  private void hold(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !running(player)) {
      return;
    }
    int back = (int) Math.round((1D - byLevel(getConfig().rateByLevel, level)) * PASS_TICKS);
    int held = 0;
    for (EffectInstance effect : List.copyOf(player.effects())) {
      PotionRecord.Entry given = PotionRecord.given(player, effect.type());
      if (effect.isInfinite() || Brews.instant(effect.type()) || given == null || effect.amplifier() > given.amplifier()
          || !PotionOrigin.fromPotion(player, effect.type())) {
        continue;
      }
      ChronosEffectStretch.restore(player, Brews.withDuration(effect, effect.durationTicks() + back));
      held++;
    }
    if (held > 0) {
      fire(player, null, player.location(), false, new Held(held));
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    runs.mark(e, RunningDose::potion);
    InteractAction action = e.action();
    if ((action == InteractAction.RIGHT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_BLOCK) && potion(e)
        && player.isSprinting()) {
      drinking.put(player.uuid(), true);
      ClientStatePort.current().keepSprint(player, KEEP_SPRINT_TICKS);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (!POTION.equals(e.item().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    boolean started = runs.take(player) != null;
    if (drinking.remove(player.uuid()) != null || started) {
      AdaptApi.scheduler().runEntity(player, () -> player.setSprinting(true), 1L);
    }
  }

  private static boolean potion(PlayerInteractEvent e) {
    return e.item() != null && POTION.equals(e.item().type());
  }

  @Override
  public Outcome run(BlockUse use) {
    Held held = context(Held.class);
    if (held == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Vec3 run = player.velocity().withY(0D);
    FxCue cue = new FxCue(CUE, FxArgs.builder().integer("held", held.count())
        .number("dx", run.x()).number("dz", run.z()).build());
    cue(player.location(), cue, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.WITCH, 3, 0.3D));
    return Outcome.QUIET;
  }

  /** How many potion effects one pass held back. */
  private record Held(int count) {
  }

  @ConfigDescription("While you sprint or slide, potion effects run down at a fraction of the normal rate.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the normal rate potion effects run down at while you run, at levels 1, 2 and 3.", impact = "Lower values make potions last longer while you run.")
    double[] rateByLevel = {0.5D, 0.35D, 0.2D};
  }
}
