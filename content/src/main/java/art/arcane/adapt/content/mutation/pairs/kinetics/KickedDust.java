package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/** Kinetics leading Excavation, second ability: a Windburst on soft ground blinds the mobs it throws. */
public final class KickedDust extends PairAbility<KickedDust.Config> {
  private static final Id CUE_DUST = Id.adapt("kinetics/kicked_dust");
  private static final Rgb DUST = new Rgb(196, 170, 124);
  private static final Id BLINDNESS = Id.minecraft("blindness");

  public KickedDust(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("suspicious_sand"));
    requires(KineticsWindburst.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().blindTicksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0 || KineticsKit.learned(KineticsWindburst.ID, p) <= 0
        || p.fallDistance() < getConfig().minFallDistance) {
      return;
    }
    BlockRef ground = KineticsKit.ground(p);
    if (KineticsKit.soft(ground.type())) {
      fire(p, e.target(), p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    List<LivingRef> foes = KineticsKit.foes(this, p, p.location(), getConfig().radius, KineticsKit.MAX_CREATURES);
    if (foes.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().blindTicksByLevel, use.level());
    for (LivingRef foe : foes) {
      foe.addEffect(EffectInstance.of(BLINDNESS, ticks, 0));
    }
    if (FieldPort.current().available()) {
      if (FieldPort.current().open(p.location(), FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, getConfig().radius * 0.8D)
          .shape(FieldSpec.Shape.CYLINDER, 2.5D).lifetimeTicks(ticks).owner(p).blocksSight()
          .args(KineticsKit.args(this).color("tint", DUST).number("alpha", 0D).build()).build()).isPresent()) {
        StealthFx.smokeScreen(this, p.location(), getConfig().radius * 0.8D, ticks,
            FxArgs.builder().color("tint", DUST).number("height", 2.5D).build(), p);
      }
    }
    cue(p.location(), new FxCue(CUE_DUST, KineticsKit.args(this).number("radius", getConfig().radius * 0.8D).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> MotionRigs.gust(this, p.location(), 0.4D, getConfig().radius * 0.8D, 10, Rgb.of(0xD6C48C), FxKind.AESTHETIC, p));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Windburst on dirt, sand or gravel throws up dust that blinds the mobs it throws.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blindness length at levels 1, 2 and 3, in ticks.", impact = "Higher values keep thrown mobs blind longer.")
    int[] blindTicksByLevel = {20, 40, 60};
    @ConfigDoc(value = "Reach of the dust around you, in blocks; matches Windburst's throw.", impact = "Higher values blind mobs farther out.")
    double radius = 4D;
    @ConfigDoc(value = "Least fall distance for the smash to throw dust, in blocks.", impact = "Higher values need a higher drop.")
    double minFallDistance = 3D;
  }
}
