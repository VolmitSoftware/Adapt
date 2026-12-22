package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestPlatform;

import java.util.LinkedHashMap;
import java.util.Map;

/** Effects, potions and creatures the brewing hook tests share. */
public final class BrewHookKit {
  public static final Id SPEED = Id.minecraft("speed");
  public static final Id STRENGTH = Id.minecraft("strength");
  public static final Id REGENERATION = Id.minecraft("regeneration");
  public static final Id POISON = Id.minecraft("poison");
  public static final Id WITHER = Id.minecraft("wither");
  public static final Id SLOWNESS = Id.minecraft("slowness");
  public static final Id INSTANT_HEALTH = Id.minecraft("instant_health");

  private BrewHookKit() {
  }

  public static void registries(TestPlatform platform) {
    for (Id effect : new Id[]{SPEED, STRENGTH, REGENERATION}) {
      platform.host().effect(effect, EffectCategory.BENEFICIAL, false);
    }
    for (Id effect : new Id[]{POISON, WITHER, SLOWNESS}) {
      platform.host().effect(effect, EffectCategory.HARMFUL, false);
    }
    platform.host().effect(INSTANT_HEALTH, EffectCategory.BENEFICIAL, true);
    platform.host().potion(Id.minecraft("swiftness"), EffectInstance.of(SPEED, 3_600, 0));
    platform.host().potion(Id.minecraft("strong_swiftness"), EffectInstance.of(SPEED, 1_800, 1));
    platform.host().potion(Id.minecraft("poison"), EffectInstance.of(POISON, 900, 0));
  }

  public static ItemRef brewed(PlayerRef brewer, Potions.Type type, EffectInstance... effects) {
    Potions.Builder builder = Potions.of(type);
    for (EffectInstance effect : effects) {
      builder.addEffect(effect);
    }
    ItemRef item = builder.build();
    Brews.stamp(item, brewer.uuid());
    return item;
  }

  public static FakeLiving zombie(SignatureBench bench, double x) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.MONSTER);
    return bench.world.add(zombie);
  }

  public static FakeLiving pet(SignatureBench bench, double x) {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    return bench.world.add(wolf);
  }

  public static Adaptation<?> gate() {
    return AdaptApi.content().adaptation(WitchsShelf.ID).orElseThrow();
  }

  /** {@code potion} thrown by the bench player breaks at {@code at}, reaching each of {@code hit} in full; not posted. */
  public static PotionSplashEvent splash(SignatureBench bench, ItemRef potion, Loc at, LivingRef... hit) {
    FakeProjectile thrown = bench.world.add(new FakeProjectile(potion.type(), at));
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    for (LivingRef living : hit) {
      affected.put(living, 1D);
    }
    return new PotionSplashEvent(thrown, potion, Brews.effects(potion), affected);
  }
}
