package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.RangedFloaters;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Brewing, third ability: an arrow hit that lifts a creature with Floaters stretches the harmful potion
 * effects on it. The server does not record who brewed an effect, so every harmful effect on the target counts.
 */
public final class LoftedDose extends PairAbility<LoftedDose.Config> {
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final int TARGET_LIMIT = 256;
  private final Map<UUID, Long> stretched = new ConcurrentHashMap<>();

  public LoftedDose(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dragon_breath"));
    requires(RangedFloaters.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stretchByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || target.hasEffect(LEVITATION)
        || getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && target.hasEffect(LEVITATION)) {
        fire(player, target, target.location(), false);
      }
    }, 1L);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    Long last = stretched.get(target.uuid());
    if (last != null && now - last < getConfig().perTargetTicks) {
      return Outcome.MISSED;
    }
    double stretch = byLevel(getConfig().stretchByLevel, use.level());
    List<EffectInstance> longer = new ArrayList<>();
    for (EffectInstance effect : target.effects()) {
      if (!LEVITATION.equals(effect.type()) && !effect.isInfinite() && PotionDoses.harmful(effect)) {
        longer.add(EffectInstance.of(effect.type(), (int) Math.round(effect.durationTicks() * stretch), effect.amplifier())
            .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()));
      }
    }
    if (longer.isEmpty()) {
      return Outcome.MISSED;
    }
    if (stretched.size() > TARGET_LIMIT) {
      stretched.values().removeIf((Long at) -> now - at > getConfig().perTargetTicks);
    }
    stretched.put(target.uuid(), now);
    for (EffectInstance effect : longer) {
      target.removeEffect(effect.type());
      target.addEffect(effect);
    }
    cue(target, FxCue.of(RangedPairCues.LOFTED_DOSE), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.WITCH, 8, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Floaters lift on a creature stretches the harmful potion effects on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "How many times their remaining time harmful effects last after the lift, at levels 1, 2 and 3.", impact = "Higher values keep the dose on longer.")
    double[] stretchByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Ticks before the same creature can be stretched again.", impact = "Lower values stretch the same creature more often.")
    int perTargetTicks = 200;
  }
}
