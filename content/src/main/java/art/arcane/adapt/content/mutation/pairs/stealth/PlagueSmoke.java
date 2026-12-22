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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Stealth leading Trag'oul, third ability: a Smoke Pellet cloud carries a plague. Every mob in or entering the cloud
 * catches Wither I, once per pellet, or Poison I when the first mob found inside already carries Poison.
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
    Set<UUID> dosed = ConcurrentHashMap.newKeySet();
    AtomicReference<Id> plague = new AtomicReference<>();
    cloud.each((int left) -> {
      List<LivingRef> inside = cloud.occupants(getConfig().maxTargets);
      if (plague.get() == null) {
        plague.set(carried(inside));
        cloud.look(StealthFx.smokeTint(tint(plague.get())));
      }
      Id type = plague.get();
      boolean caught = false;
      for (LivingRef other : inside) {
        if (other instanceof PlayerRef || !canDamageTarget(player, other) || !dosed.add(other.uuid()) || other.hasEffect(type)) {
          continue;
        }
        other.addEffect(EffectInstance.of(type, ticks, 0));
        caught = true;
      }
      if (caught) {
        cue(cloud.center(), StealthFx.smokeLace(cloud.radius(), tint(type)), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> fx.burst(Particles.SMOKE, 1, cloud.radius() * 0.18D));
      }
    });
    return Outcome.INSTANT;
  }

  /** The Poison or Wither the first mob inside already carries, else Wither. */
  private static Id carried(List<LivingRef> inside) {
    for (LivingRef carrier : inside) {
      EffectInstance effect = carrier instanceof PlayerRef ? null : plague(carrier);
      if (effect != null) {
        return effect.type();
      }
    }
    return WITHER;
  }

  private static Rgb tint(Id plague) {
    return WITHER.equals(plague) ? WITHER_TINT : POISON_TINT;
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

  @ConfigDescription("Every mob in your Smoke Pellet cloud catches Wither, or the Poison a mob in it already carries.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the plague lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the plague on longer.")
    long[] spreadMillisByLevel = {4000L, 6000L, 8000L};
    @ConfigDoc(value = "Most creatures checked on each pulse.", impact = "Bounds work in crowded clouds.")
    int maxTargets = 32;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8000L};
    }
  }
}
