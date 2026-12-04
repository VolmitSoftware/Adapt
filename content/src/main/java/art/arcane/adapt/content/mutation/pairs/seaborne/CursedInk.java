package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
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
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneInkVeil;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** Seaborne leading Trag'oul, second ability: monsters your Ink Veil blinds also get Curse of Frailty. */
public final class CursedInk extends PairAbility<CursedInk.Config> {
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public CursedInk(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fermented_spider_eye"));
    requires(SeaborneInkVeil.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      InkWatch.watch(e, (PlayerRef owner, List<LivingRef> blinded) -> fire(owner, null, owner.location(), false, blinded));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    List<?> blinded = context(List.class);
    if (blinded == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().ticksByLevel, use.level());
    boolean registered = Declarations.registered();
    for (Object entry : blinded) {
      if (entry instanceof LivingRef monster) {
        SeaborneKit.layer(monster, SeaborneDeclarations.Layers.SOUL_INK, 0, ticks);
        AdaptApi.scheduler().runEntity(monster, () -> {
          monster.addEffect(EffectInstance.of(registered ? AdaptIds.Effects.FRAILTY : WEAKNESS, ticks, 0).withAmbient(true));
          monster.addEffect(EffectInstance.of(SLOWNESS, ticks, 0).withAmbient(true));
        });
      }
    }
    cue(use.player().location().add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.FRAILTY_CURSE, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.SOUL, 8, 0D, 0D, 0D, 0.6D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Monsters blinded by your Ink Veil are also cursed with Curse of Frailty's weakness and slowness.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the curse lasts at levels 1, 2 and 3.", impact = "Higher values keep monsters weak longer.")
    int[] ticksByLevel = {60, 80, 100};
  }
}
