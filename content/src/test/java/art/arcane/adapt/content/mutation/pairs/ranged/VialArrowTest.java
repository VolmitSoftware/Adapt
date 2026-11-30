package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Brewing, first ability: Vial Arrow carries the off-hand splash potion to where the arrow lands. */
class VialArrowTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SPLASH = Id.minecraft("splash_potion");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillBrewing.class));
    archery = new Archery(bench);
    bench.platform.host().potion(POISON, EffectInstance.of(POISON, 200, 0));
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    FakeItem potion = new FakeItem(SPLASH, 2);
    potion.setPotionContents(PotionContents.of(POISON));
    bench.player.inventory().setOffHand(potion);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFullDrawCarriesThePotionToTheTargetAtPartStrength() {
    bench.ability("ranged", "brewing", AbilitySlot.FIRST, 1);

    archery.hit(archery.loose(), zombie, 3D);

    assertThat(zombie.hasEffect(POISON)).isTrue();
    assertThat(zombie.effect(POISON).durationTicks()).isBetween(1, 80);
    assertThat(bench.player.hasEffect(POISON)).isFalse();
  }

  @Test
  void onePotionLastsTwoShotsAtTheFirstLevel() {
    bench.ability("ranged", "brewing", AbilitySlot.FIRST, 1);

    archery.loose();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
    archery.loose();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
    archery.loose();
    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void aHalfDrawnShotCarriesNothing() {
    bench.ability("ranged", "brewing", AbilitySlot.FIRST, 3);

    FakeProjectile arrow = archery.loose(0.5F, new Vec3(0D, 0D, 1D));
    archery.hit(arrow, zombie, 3D);

    assertThat(zombie.hasEffect(POISON)).isFalse();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(2);
  }
}
