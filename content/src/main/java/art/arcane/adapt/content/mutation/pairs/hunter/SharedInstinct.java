package art.arcane.adapt.content.mutation.pairs.hunter;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterResistance;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * Hunter leading Golemancy, first ability: when a hit sets off Blood Frenzy (Hunter's Strength and Speed) or Hunter's
 * Resistance, your golems nearby get strength, speed or resistance for part of the time.
 */
public final class SharedInstinct extends PairAbility<SharedInstinct.Config> {
  public SharedInstinct(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && (HunterKit.reacts(player, BloodFrenzy.ID) || HunterKit.reacts(player, HunterResistance.ID))) {
      fire(player, null, null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double share = byLevel(getConfig().shareByLevel, use.level());
    List<EffectInstance> shared = new ArrayList<>(3);
    if (HunterKit.reacts(player, BloodFrenzy.ID)) {
      int ticks = (int) Math.round(getConfig().frenzyTicks * share);
      shared.add(EffectInstance.of(HunterKit.STRENGTH, ticks, 0));
      shared.add(EffectInstance.of(HunterKit.SPEED, ticks, 0));
    }
    EffectInstance resistance = player.effect(HunterKit.RESISTANCE);
    if (resistance != null && resistance.durationTicks() > 0 && HunterKit.reacts(player, HunterResistance.ID)) {
      shared.add(EffectInstance.of(HunterKit.RESISTANCE, (int) Math.round(resistance.durationTicks() * share),
          resistance.amplifier()));
    }
    if (shared.isEmpty()) {
      return Outcome.MISSED;
    }
    int given = 0;
    for (GolemHandle handle : HunterKit.golems(player, byLevel(getConfig().radiusByLevel, use.level()))) {
      MobRef golem = handle.entity();
      AdaptApi.scheduler().runEntity(golem, () -> {
        for (EffectInstance effect : shared) {
          if (effect.durationTicks() > 0) {
            golem.addEffect(effect);
          }
        }
        HunterFidelity.layer(golem, HunterFidelity.LAYER_INSTINCT_AURA, 0, HunterFidelity.FOCUS,
            (int) Math.round(getConfig().frenzyTicks * share));
        cue(golem.location().add(0D, golem.height(), 0D), new FxCue(HunterPairCues.ROUSE, FxArgs.builder().color("tint", HunterFidelity.FOCUS).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .burst(Particles.ANGRY_VILLAGER, 2, 0.3D));
      });
      given++;
    }
    return given > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("When a hit sets off Blood Frenzy or Hunter's Resistance, your golems nearby share the buffs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from you golems share the buffs at levels 1, 2 and 3, in blocks.", impact = "Higher values reach golems farther away.")
    double[] radiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Share of the buff's length the golems get at levels 1, 2 and 3.", impact = "Higher values keep golems buffed longer.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Full length of the strength and speed golems take from Blood Frenzy, in ticks.", impact = "Higher values keep golems strong and fast longer.")
    int frenzyTicks = 100;
  }
}
