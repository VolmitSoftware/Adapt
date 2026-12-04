package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Tragoul, second ability: a running Charge Lance hit drains health back to you. */
public final class LanceDrain extends PairAbility<LanceDrain.Config> {
  private static final Id CUE_THREAD = Id.adapt("kinetics/lance_drain");
  private final Map<UUID, KineticsKit.Run> runs = playerState();

  public LanceDrain(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("beetroot"));
    requires(KineticsChargeLance.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      KineticsKit.track(runs, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null || KineticsKit.learned(KineticsChargeLance.ID, combat.attacker()) <= 0) {
      return;
    }
    double speed = KineticsKit.speed(runs, combat.attacker());
    if (speed >= getConfig().minSpeed) {
      fire(combat.attacker(), combat.target(), combat.target().location(),
          Mutations.farmed(combat.attacker(), combat.target()), new Charge(e, speed));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    Charge charge = context(Charge.class);
    if (target == null || charge == null || p.health() >= p.maxHealth()) {
      return Outcome.MISSED;
    }
    double share = Math.min(1D, Math.max(0D,
        (charge.speed() - getConfig().minSpeed) / (getConfig().fullSpeed - getConfig().minSpeed)));
    double drain = Math.min(target.health(), byLevel(getConfig().drainByLevel, use.level()) * share);
    if (drain <= 0D) {
      return Outcome.MISSED;
    }
    charge.hit().setDamage(charge.hit().damage() + drain);
    p.regainHealth(drain, EntityRegainHealthEvent.Reason.MAGIC);
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE_THREAD, KineticsKit.args(this).number("dx", p.location().x() - target.location().x())
        .number("dz", p.location().z() - target.location().z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> Looks.tetherRig(this, target.location().add(0D, target.height() * 0.5D, 0D),
        p.location().add(0D, 1D, 0D), 10, Rgb.of(0x96121A), FxKind.AESTHETIC, p));
    return Outcome.INSTANT;
  }

  private record Charge(EntityDamageByEntityEvent hit, double speed) {
  }

  @ConfigDescription("A running Charge Lance hit drains health back to you; the faster you ran, the more it takes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health drained at full speed at levels 1, 2 and 3.", impact = "Higher values heal you more per charge.")
    double[] drainByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Least run speed for any drain, in blocks per tick.", impact = "Higher values need a faster run.")
    double minSpeed = 0.18D;
    @ConfigDoc(value = "Run speed that drains the full amount, in blocks per tick.", impact = "Higher values need a faster run for the full drain.")
    double fullSpeed = 0.3D;

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 3_000L, 3_000L};
    }
  }
}
