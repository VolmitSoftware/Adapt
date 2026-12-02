package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Stealth leading Trag'oul, third ability: Poison or Wither spreads through a Smoke Pellet cloud. The first mob found
 * inside carrying either passes it to every other mob in the cloud, once per pellet.
 */
public final class PlagueSmoke extends SmokeAbility<PlagueSmoke.Config> {
  private static final Id WITHER = Id.minecraft("wither");
  private static final Rgb WITHER_TINT = new Rgb(36, 30, 30);
  private static final Rgb POISON_TINT = new Rgb(96, 168, 60);
  private static final List<Id> PLAGUES = List.of(Id.minecraft("wither"), Id.minecraft("poison"));

  public PlagueSmoke(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().spreadMillisByLevel, level), 0), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    SmokeThrow.Cloud cloud = context(SmokeThrow.Cloud.class);
    if (cloud == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int ticks = (int) (byLevel(getConfig().spreadMillisByLevel, use.level()) / 50L);
    AtomicBoolean spread = new AtomicBoolean();
    cloud.each((int left) -> {
      if (spread.get()) {
        return;
      }
      List<LivingRef> inside = cloud.occupants(getConfig().maxTargets);
      for (LivingRef carrier : inside) {
        EffectInstance plague = plague(carrier);
        if (plague == null || carrier instanceof PlayerRef) {
          continue;
        }
        spread.set(true);
        cloud.look(StealthFx.smokeTint(WITHER.equals(plague.type()) ? WITHER_TINT : POISON_TINT));
        for (LivingRef other : inside) {
          if (other != carrier && !(other instanceof PlayerRef) && canDamageTarget(player, other)) {
            other.addEffect(EffectInstance.of(plague.type(), ticks, plague.amplifier()));
          }
        }
        cue(cloud.center(), StealthFx.smokeLace(cloud.radius(), WITHER.equals(plague.type()) ? WITHER_TINT : POISON_TINT),
            FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> fx.burst(Particles.SCULK_SOUL, 10, cloud.radius() * 0.5D));
        return;
      }
    });
    return Outcome.INSTANT;
  }

  private static EffectInstance plague(LivingRef carrier) {
    for (Id type : PLAGUES) {
      EffectInstance effect = carrier.effect(type);
      if (effect != null) {
        return effect;
      }
    }
    return null;
  }

  @ConfigDescription("Poison or Wither on one mob in your Smoke Pellet cloud spreads to every other mob in it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the spread effect lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the plague on longer.")
    long[] spreadMillisByLevel = {3_000L, 5_000L, 7_000L};
    @ConfigDoc(value = "Most creatures checked on each pulse.", impact = "Bounds work in crowded clouds.")
    int maxTargets = 32;
  }
}
