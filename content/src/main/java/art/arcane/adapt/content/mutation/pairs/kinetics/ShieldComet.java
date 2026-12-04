package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMeteorCadence;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Blocking, first ability: a Meteor Cadence dive with a shield lands shield first, adding part of a
 * Bulwark Bash to the smash, slowing what it throws and softening your landing.
 */
public final class ShieldComet extends PairAbility<ShieldComet.Config> {
  private static final Id CUE_FACE = Id.adapt("kinetics/shield_comet");
  private static final Id LAYER_HEAT = LayerLook.declare(Id.adapt("kinetics/shield_heat"), LayerLook.item(LayerLook.Anchor.OFF_HAND));
  private static final Rgb HEAT = new Rgb(255, 120, 40);
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final long WINDOW_MILLIS = 1500L;
  private final Map<UUID, Landing> landings = playerState();

  public ShieldComet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_door"));
    requires(KineticsMeteorCadence.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().bashBonus * byLevel(getConfig().bashShareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50D, 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().fallCutByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0 && BlockingShields.isShield(p.inventory().offHand())
        && KineticsKit.learned(KineticsMeteorCadence.ID, p) > 0) {
      fire(p, e.target(), p.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || landings.isEmpty() || !(e.entity() instanceof PlayerRef p)) {
      return;
    }
    Landing landing = landings.get(p.uuid());
    if (landing == null || System.currentTimeMillis() - landing.at() > WINDOW_MILLIS) {
      return;
    }
    if (e.cause() == DamageCause.FALL && !landing.fallDone()) {
      landings.put(p.uuid(), new Landing(landing.target(), landing.bonus(), landing.fallCut(), landing.at(), landing.hitDone(), true));
      double left = e.damage() * (1D - landing.fallCut());
      if (left <= 0.01D) {
        e.setCancelled(true);
      } else {
        e.setDamage(left);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || landings.isEmpty() || !(e.damager() instanceof PlayerRef p)) {
      return;
    }
    Landing landing = landings.get(p.uuid());
    if (landing != null && !landing.hitDone() && landing.target().equals(e.entity().uuid())
        && System.currentTimeMillis() - landing.at() <= WINDOW_MILLIS) {
      landings.put(p.uuid(), new Landing(landing.target(), landing.bonus(), landing.fallCut(), landing.at(), true, landing.fallDone()));
      e.setDamage(e.damage() * (1D + landing.bonus()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    landings.put(p.uuid(), new Landing(target.uuid(), getConfig().bashBonus * byLevel(getConfig().bashShareByLevel, level),
        byLevel(getConfig().fallCutByLevel, level), System.currentTimeMillis(), false, false));
    int slow = byLevel(getConfig().slowTicksByLevel, level);
    Vec3 facing = p.location().direction().withY(0D);
    ShockSpec shock = new ShockSpec(getConfig().radius, 0.8D, 5, p);
    ShockPort.current().shock(p.location(), facing.lengthSquared() > 1.0E-6D ? shock.cone(facing.normalize(), 160D) : shock);
    if (LayerPort.current().available()) {
      LayerPort.current().show(p, LayerSpec.of(LAYER_HEAT).item(p.inventory().offHand()).tint(HEAT).forTicks(20));
    }
    cue(p.location(), KineticsKit.cue(CUE_FACE, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    for (LivingRef foe : KineticsKit.foes(this, p, p.location(), getConfig().radius, KineticsKit.MAX_CREATURES)) {
      foe.addEffect(EffectInstance.of(SLOWNESS, slow, getConfig().slowAmplifier));
    }
    return Outcome.INSTANT;
  }

  private record Landing(UUID target, double bonus, double fallCut, long at, boolean hitDone, boolean fallDone) {
  }

  @ConfigDescription("A Meteor Cadence dive holding a shield lands shield first: a bash on the target, slowed throws and a softer landing.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the bash bonus the smash target takes at levels 1, 2 and 3.", impact = "Higher values make the landing hit harder.")
    double[] bashShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Slowness length on thrown mobs at levels 1, 2 and 3, in ticks.", impact = "Higher values keep thrown mobs slow longer.")
    int[] slowTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Share of the landing's fall damage cut at levels 1, 2 and 3.", impact = "Higher values make the landing safer.")
    double[] fallCutByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Full bash bonus on the smash target, as a share of its damage; Bulwark Bash's own bonus at its first level.", impact = "Higher values make the landing hit harder.")
    double bashBonus = 0.3D;
    @ConfigDoc(value = "Reach of the slow around the landing, in blocks; matches Windburst.", impact = "Higher values slow mobs farther out.")
    double radius = 5D;
    @ConfigDoc(value = "Slowness strength, 0 for Slowness I.", impact = "Higher values slow thrown mobs more.")
    int slowAmplifier = 1;
  }
}
