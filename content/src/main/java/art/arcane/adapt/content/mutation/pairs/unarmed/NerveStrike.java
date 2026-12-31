package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressure;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Unarmed leading Stealth, second ability: an unseen combo hit presses harder and silences the mob. */
public final class NerveStrike extends PairAbility<NerveStrike.Config> {
  private static final Rgb INK_TINT = new Rgb(40, 34, 64);
  private final Map<UUID, Long> unseen = new ConcurrentHashMap<>();

  public NerveStrike(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
    requires(art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stepsByLevel, level), 1);
    statLore(v, Format.duration(getConfig().silenceTicks * 50D, 1), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.LOW)
  public void spot(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && getActiveLevel(player) > 0
        && PickpocketJab.undetected(player, e.entity() instanceof LivingRef victim ? victim : null)) {
      unseen.put(player.uuid(), e.dispatchId());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Long hit = unseen.remove(player.uuid());
    if (hit != null && hit == e.dispatchId() && !e.isCancelled() && e.entity() instanceof LivingRef victim
        && UnarmedKit.bareHanded(player) && UnarmedKit.combo(player) != null) {
      fire(player, victim, victim.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    if (victim == null) {
      return Outcome.MISSED;
    }
    for (int step = 1; step < byLevel(getConfig().stepsByLevel, use.level()); step++) {
      UnarmedPressure.stack(victim, UnarmedPressure.SLOWNESS, getConfig().maxSlownessAmplifier,
          getConfig().slownessTicks);
    }
    if (UnarmedFx.effect(victim, AdaptIds.Effects.SILENCED, getConfig().silenceTicks, 0)) {
      UnarmedFx.layer(victim, AdaptIds.Layers.UNARMED_PRESSURE_POINTS, 1, INK_TINT, getConfig().silenceTicks, null);
    } else if (!victim.isSilent()) {
      victim.setSilent(true);
      AdaptApi.scheduler().runEntity(victim, () -> victim.setSilent(false), getConfig().silenceTicks);
    }
    cue(victim.location().add(0D, victim.height(), 0D), FxCue.of(UnarmedDeclarations.cue("nerve")), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 1, 0D, 0D, 0D, 0.08D, 0.004D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Pressure Point from an unseen hit presses harder and silences the mob.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Slowness steps an unseen hit adds at once at levels 1, 2 and 3.", impact = "Higher values slow the mob sooner.")
    int[] stepsByLevel = {2, 2, 3};
    @ConfigDoc(value = "Highest Slowness amplifier the extra steps reach.", impact = "Higher values slow the mob more.")
    int maxSlownessAmplifier = 3;
    @ConfigDoc(value = "Ticks the extra Slowness lasts.", impact = "Higher values keep it slow longer.")
    int slownessTicks = 60;
    @ConfigDoc(value = "Ticks the mob stays silent.", impact = "Higher values keep it quiet longer.")
    int silenceTicks = 60;
  }
}
