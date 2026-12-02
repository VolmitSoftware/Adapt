package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismMotion;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Chronos, third ability: sneaking while falling with a flower in hand drifts you down slowly, paid
 * in food for the height you drift.
 */
public final class DandelionDrift extends PairAbility<DandelionDrift.Config> {
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");
  private static final int HOLD_TICKS = 10;
  private static final double DRIFT_RATE = 0.08D;
  private final Map<UUID, Drift> drifting = new ConcurrentHashMap<>();

  public DandelionDrift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dandelion"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksPerFoodByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> tend(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    drifting.remove(e.player().uuid());
  }

  private void tend(PlayerRef player) {
    int level = getActiveLevel(player);
    Drift drift = drifting.get(player.uuid());
    boolean falling = level > 0 && drifts(player) && !player.isOnGround() && !player.isFlying()
        && player.velocity().y() < 0D && player.foodLevel() > 0;
    if (!falling) {
      if (drift != null) {
        drifting.remove(player.uuid());
        player.removeEffect(SLOW_FALLING);
      }
      return;
    }
    if (drift == null) {
      fire(player, null, player.location(), false);
      return;
    }
    drift.carried += Math.max(0D, drift.lastY - player.location().y());
    drift.lastY = player.location().y();
    double perFood = byLevel(getConfig().blocksPerFoodByLevel, level);
    while (drift.carried >= perFood) {
      drift.carried -= perFood;
      player.setFoodLevel(Math.max(0, player.foodLevel() - 1));
    }
    if (player.foodLevel() <= 0) {
      drifting.remove(player.uuid());
      player.removeEffect(SLOW_FALLING);
      return;
    }
    hold(player);
  }

  /** Sneaking with a flower in hand while the drift binding follows Sneak; else holding the binding. */
  private static boolean drifts(PlayerRef player) {
    return BindingRoute.vanilla(player, HerbalismDeclarations.DRIFT)
        ? player.isSneaking() && HerbalismParts.holdsFlower(player)
        : BindingRoute.down(player, HerbalismDeclarations.DRIFT);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    drifting.put(player.uuid(), new Drift(player.location().y()));
    hold(player);
    HerbalismFidelity.cue(this, player.location(), "drift_lift", FxArgs.EMPTY, FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.SPORE_BLOSSOM_AIR, 10, 0, 0.6D, 0, 0.6D, 0.01D));
    return Outcome.lasting(player, HOLD_TICKS);
  }

  /** Food is paid: the client glides on the drift binding where it predicts motion, else Slow Falling holds. */
  private void hold(PlayerRef player) {
    if (ExcavationFidelity.charge(player, HerbalismMotion.DANDELION_DRIFT, getActiveLevel(player),
        Map.of("rate", DRIFT_RATE), 1)) {
      return;
    }
    player.addEffect(EffectInstance.of(SLOW_FALLING, HOLD_TICKS, 0).withParticles(false).withIcon(false));
  }

  private static final class Drift {
    private double lastY;
    private double carried;

    private Drift(double lastY) {
      this.lastY = lastY;
    }
  }

  @ConfigDescription("Sneak while falling with a flower in hand to drift down slowly, paying food for the height.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks drifted for each food point at levels 1, 2 and 3.", impact = "Higher values make drifting cheaper.")
    double[] blocksPerFoodByLevel = {6D, 8D, 10D};
  }
}
