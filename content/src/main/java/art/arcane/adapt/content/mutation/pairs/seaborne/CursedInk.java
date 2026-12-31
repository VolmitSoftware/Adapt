package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxTimeline;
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
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** Seaborne leading Trag'oul, second ability: monsters your Ink Veil blinds also get Curse of Frailty. */
public final class CursedInk extends PairAbility<CursedInk.Config> {
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SCULK_SPREAD = Id.minecraft("block.sculk.spread");
  private static final ParticleSpec BLOOD = Particles.dust(Rgb.of(0x8A1E1E), 0.9F);

  public CursedInk(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fermented_spider_eye"));
    requires(SeaborneInkVeil.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50L, 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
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
    PlayerRef player = use.player();
    boolean first = true;
    for (Object entry : blinded) {
      if (entry instanceof LivingRef monster) {
        AdaptApi.scheduler().runEntity(monster, () -> {
          monster.addEffect(EffectInstance.of(registered ? AdaptIds.Effects.FRAILTY : WEAKNESS, ticks, 0).withAmbient(true));
          monster.addEffect(EffectInstance.of(SLOWNESS, ticks, 0).withAmbient(true));
        });
        curse(player, monster, ticks, first);
        first = false;
      }
    }
    return Outcome.INSTANT;
  }

  /** The blood haze on one cursed monster for {@code ticks}, ended early when it dies; plain dust without the mod. */
  private void curse(PlayerRef player, LivingRef monster, int ticks, boolean first) {
    FxAttach haze = Fx.attach(this, monster, new FxCue(SeaborneDeclarations.Cues.CURSED_INK, FxArgs.builder()
        .integer("ticks", ticks).flag("first", first).number("width", monster.width()).number("height", monster.height())
        .build()), FxKind.AESTHETIC, player);
    if (!haze.active()) {
      FxTimeline.follow(this, monster, FxKind.AESTHETIC, player).duration(ticks).frame((FxEmitter fx, int tick, double progress) -> {
        if (tick == 0) {
          fx.particle(BLOOD, 6, 0D, monster.height() * 0.7D, 0D, monster.width() * 0.4D, 0D);
          if (first) {
            fx.sound(SCULK_SPREAD, 0.5F, 1.2F);
          }
        } else if (tick % 12 == 0) {
          fx.particle(BLOOD, 1, 0D, monster.height() * 0.7D, 0D, monster.width() * 0.4D, 0D);
        }
      }).start();
      return;
    }
    if (!AdaptApi.scheduler().runEntity(monster, haze::end, ticks, haze::end)) {
      haze.end();
    }
  }

  @ConfigDescription("Monsters blinded by your Ink Veil are also cursed with Curse of Frailty's weakness and slowness.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the curse lasts at levels 1, 2 and 3.", impact = "Higher values keep monsters weak longer.")
    int[] ticksByLevel = {80, 110, 140};
  }
}
