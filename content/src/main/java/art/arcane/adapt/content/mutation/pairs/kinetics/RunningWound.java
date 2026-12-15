package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Swords, first ability: a Charge Lance hit at speed opens a bleed that ignores armor; faster hits bleed longer. */
public final class RunningWound extends PairAbility<RunningWound.Config> {
  private static final Id CUE_DRIP = Id.adapt("kinetics/running_wound");
  private static final Id MAGIC = Id.minecraft("magic");
  private static final int SECOND = 20;
  private final Map<UUID, KineticsKit.Run> runs = playerState();

  public RunningWound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
    requires(KineticsChargeLance.ID, SwordsBloodyBlade.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().jogSecondsByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().fullSecondsByLevel, level), 0), 2);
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

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null || KineticsKit.learned(KineticsChargeLance.ID, combat.attacker()) <= 0
        || KineticsKit.learned(SwordsBloodyBlade.ID, combat.attacker()) <= 0) {
      return;
    }
    double speed = KineticsKit.speed(runs, combat.attacker());
    if (speed >= getConfig().jogSpeed) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false, speed);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Double speed = context(Double.class);
    LivingRef target = use.target();
    PlayerRef p = use.player();
    if (speed == null || target == null || !canDamageTarget(p, target)) {
      return Outcome.MISSED;
    }
    double share = Math.min(1D, Math.max(0D, (speed - getConfig().jogSpeed) / (getConfig().fullSpeed - getConfig().jogSpeed)));
    int jog = byLevel(getConfig().jogSecondsByLevel, use.level());
    int seconds = (int) Math.round(jog + ((byLevel(getConfig().fullSecondsByLevel, use.level()) - jog) * share));
    for (int i = 1; i <= seconds; i++) {
      AdaptApi.scheduler().runEntity(target, () -> {
        if (target.isValid() && !target.isDead()) {
          PeriodicDamage.pulse(target, () -> target.damage(getConfig().damagePerSecond, MAGIC, p.isOnline() ? p : null));
          cue(target, KineticsKit.cue(CUE_DRIP, this), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
        }
      }, (long) i * SECOND);
    }
    if (LayerPort.current().available()) {
      LayerPort.current().show(target, LayerSpec.of(KineticsMotionIds.LAYER_BLEED).forTicks(seconds * SECOND));
    }
    return Outcome.lasting(target, seconds * SECOND);
  }

  @ConfigDescription("A Charge Lance hit at speed opens a bleed like Bloody Blade's that ignores armor; faster hits bleed longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bleed seconds at a jog at levels 1, 2 and 3.", impact = "Higher values bleed slow hits longer.")
    int[] jogSecondsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Bleed seconds at full charge at levels 1, 2 and 3.", impact = "Higher values bleed full charges longer.")
    int[] fullSecondsByLevel = {3, 4, 5};
    @ConfigDoc(value = "Damage the bleed deals each second.", impact = "Higher values make the bleed deadlier.")
    double damagePerSecond = 1D;
    @ConfigDoc(value = "Run speed that counts as a jog, in blocks per tick.", impact = "Higher values need a faster run.")
    double jogSpeed = 0.18D;
    @ConfigDoc(value = "Run speed that counts as a full charge, in blocks per tick.", impact = "Higher values need a faster run for the longest bleed.")
    double fullSpeed = 0.3D;
  }
}
