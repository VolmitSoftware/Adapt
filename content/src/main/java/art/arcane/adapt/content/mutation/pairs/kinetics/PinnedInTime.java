package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.kinetics.KineticsImpalePin;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Kinetics leading Chronos, first ability: an Impale Pin hit freezes the target and holds its damage until it thaws. */
public final class PinnedInTime extends PairAbility<PinnedInTime.Config> {
  private static final Id CUE_FREEZE = Id.adapt("kinetics/time_pin");
  private static final Id CUE_SHATTER = Id.adapt("kinetics/time_shatter");
  private static final Id LAYER_CRACKS = LayerLook.declare(Id.adapt("kinetics/time_cracks"), LayerLook.crack(LayerLook.Anchor.CHEST));
  private static final Vec3 STILL = new Vec3(0D, 0D, 0D);
  private static final Id MAGIC = Id.minecraft("magic");
  private final Map<UUID, Frozen> frozen = new ConcurrentHashMap<>();

  public PinnedInTime(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("repeater"));
    requires(KineticsImpalePin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().freezeTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().releaseBonusByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    frozen.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || frozen.containsKey(e.entity().uuid())) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat != null && !(combat.target() instanceof PlayerRef) && KineticsKit.pins(combat.attacker(), combat.target())) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void hold(EntityDamageEvent e) {
    Frozen held = frozen.isEmpty() || e.isCancelled() ? null : frozen.get(e.entity().uuid());
    if (held != null) {
      int cracks = held.add(e.damage());
      e.setCancelled(true);
      if (LayerPort.current().available() && e.entity() instanceof LivingRef living) {
        LayerPort.current().show(living, LayerSpec.of(LAYER_CRACKS).value(cracks));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !target.isValid() || frozen.containsKey(target.uuid())) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    int ticks = byLevel(getConfig().freezeTicksByLevel, use.level());
    double bonus = byLevel(getConfig().releaseBonusByLevel, use.level());
    Frozen held = new Frozen(TemporalFreezeRegistry.acquire(target));
    frozen.put(target.uuid(), held);
    target.setAi(false);
    target.setVelocity(STILL);
    TimePort.current().scale(target, 0.0D, ticks);
    cue(target.location().add(0D, target.height() * 0.5D, 0D), KineticsKit.cue(CUE_FREEZE, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> Looks.waveRig(this, target.location().add(0D, target.height() * 0.5D, 0D), 0.7D, 0.7D, 14,
        Rgb.of(0xE8C878), FxKind.AESTHETIC, p));
    AdaptApi.scheduler().runEntity(target, () -> thaw(p, target, held, bonus), ticks, () -> {
      frozen.remove(target.uuid());
      TemporalFreezeRegistry.forget(target.uuid());
    });
    return Outcome.lasting(target, ticks);
  }

  private void thaw(PlayerRef p, LivingRef target, Frozen held, double bonus) {
    frozen.remove(target.uuid());
    TemporalFreezeRegistry.release(target, held.lease(), STILL);
    if (!target.isValid()) {
      return;
    }
    LayerPort.current().hide(target, LAYER_CRACKS);
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE_SHATTER,
        KineticsKit.args(this).integer("cracks", held.hits()).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        p.isOnline() ? p : null, (FxEmitter fx) -> { });
    double owed = held.total() * (1D + bonus);
    if (owed > 0D) {
      target.damage(owed, MAGIC, p.isOnline() ? p : null);
    }
  }

  private static final class Frozen {
    private final TemporalFreezeRegistry.Lease lease;
    private double total;
    private int hits;

    private Frozen(TemporalFreezeRegistry.Lease lease) {
      this.lease = lease;
    }

    synchronized int add(double damage) {
      total += Math.max(0D, damage);
      return ++hits;
    }

    synchronized int hits() {
      return hits;
    }

    synchronized double total() {
      return total;
    }

    TemporalFreezeRegistry.Lease lease() {
      return lease;
    }
  }

  @ConfigDescription("An Impale Pin spear hit freezes the target; damage it takes while frozen lands all at once when it thaws.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Freeze length at levels 1, 2 and 3, in ticks.", impact = "Higher values hold the target longer.")
    int[] freezeTicksByLevel = {10, 20, 30};
    @ConfigDoc(value = "Extra share of the held damage dealt on release at levels 1, 2 and 3.", impact = "Higher values make the thaw hit harder.")
    double[] releaseBonusByLevel = {0D, 0.1D, 0.2D};

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
