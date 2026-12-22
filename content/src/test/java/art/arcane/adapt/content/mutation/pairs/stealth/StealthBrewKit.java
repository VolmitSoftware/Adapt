package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;

import java.util.List;

/** Shared steps for the Stealth leading Brewing tests: a clock that moves when told to, potions and thrown bottles. */
final class StealthBrewKit {
  static final Id WEAKNESS = Id.minecraft("weakness");
  static final Id BLINDNESS = Id.minecraft("blindness");
  static final Id WITHER = Id.minecraft("wither");
  static final Id INVISIBILITY = Id.minecraft("invisibility");

  private final SignatureBench bench;
  private final Clock clock = new Clock(System.currentTimeMillis());

  StealthBrewKit(SignatureBench bench) {
    this.bench = bench;
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    bench.platform.host().effect(WEAKNESS, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(BLINDNESS, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(WITHER, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(INVISIBILITY, EffectCategory.BENEFICIAL, false);
  }

  /** Moves the clock and the scheduler on by {@code ticks}. */
  void pass(int ticks) {
    clock.advance(ticks * 50L);
    bench.advance(ticks);
  }

  /** A bottle of {@code type} giving {@code effects}. */
  ItemRef potion(String type, EffectInstance... effects) {
    ItemRef potion = bench.platform.host().items().create(Id.minecraft(type));
    potion.setPotionContents(PotionContents.of(null).withCustomEffects(List.of(effects)));
    return potion;
  }

  /** A thrown {@code potion} of the bench player breaking at {@code at}. */
  FakeProjectile thrown(ItemRef potion, Loc at, LivingRef shooter) {
    FakeProjectile bottle = new FakeProjectile(potion.type(), at);
    bottle.setShooter(shooter);
    bottle.setItem(potion);
    return bottle;
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
