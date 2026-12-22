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
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Hunter leading Taming, second ability: when a hit sets off Blood Frenzy, which stands in for Hunter's Speed and
 * Strength, pets near you get speed and strength at half its length.
 */
public final class PackAdrenaline extends PairAbility<PackAdrenaline.Config> {
  public PackAdrenaline(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("beef"));
    requires(BloodFrenzy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && HunterKit.reacts(player, BloodFrenzy.ID)) {
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    List<LivingRef> pets = HunterKit.pets(use.player(), byLevel(getConfig().radiusByLevel, use.level()));
    if (pets.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = Math.max(1, getConfig().frenzyTicks / 2);
    for (LivingRef pet : pets) {
      AdaptApi.scheduler().runEntity(pet, () -> {
        pet.addEffect(EffectInstance.of(HunterKit.SPEED, ticks, 0));
        pet.addEffect(EffectInstance.of(HunterKit.STRENGTH, ticks, 0));
        HunterFidelity.layer(pet, HunterFidelity.LAYER_PACK_AURA, 0, HunterFidelity.BLOOD, ticks);
        cue(pet.location().add(0D, pet.height(), 0D), new FxCue(HunterPairCues.ROUSE, FxArgs.builder().color("tint", HunterFidelity.BLOOD).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter
            .burst(Particles.ANGRY_VILLAGER, 2, 0.3D));
      });
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("When a hit sets off Blood Frenzy, pets near you get speed and strength at half its length.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from you pets share the frenzy at levels 1, 2 and 3, in blocks.", impact = "Higher values reach pets farther away.")
    double[] radiusByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Full length of Blood Frenzy's speed and strength for pets, in ticks; pets get half.", impact = "Higher values keep pets frenzied longer.")
    int frenzyTicks = 100;
  }
}
