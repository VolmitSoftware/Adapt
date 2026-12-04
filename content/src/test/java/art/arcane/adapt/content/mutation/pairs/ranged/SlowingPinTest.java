package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Chronos, third ability: Slowing Pin stacks pinning hits into a root. */
class SlowingPinTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillChronos.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void eachPinningHitSlowsAndTheFifthRoots() {
    bench.ability("ranged", "chronos", AbilitySlot.THIRD, 1);

    pinningHit();
    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isZero();
    for (int i = 0; i < 4; i++) {
      pinningHit();
    }

    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(10);
  }

  @Test
  void theTopLevelRootsInThreeHits() {
    bench.ability("ranged", "chronos", AbilitySlot.THIRD, 3);

    pinningHit();
    pinningHit();
    pinningHit();

    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(10);
  }

  @Test
  void anUnpinnedHitStacksNothing() {
    bench.ability("ranged", "chronos", AbilitySlot.THIRD, 3);

    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(2);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  private void pinningHit() {
    bench.upgrade("ranged", HuntersWeb.class, 1);
    AdaptAttributeService.get().applyTimed(zombie, RangedPinningShot.ID.toString(), "pin", Attributes.MOVEMENT_SPEED,
        -0.3D, AttributeOperation.ADD_MULTIPLIED_TOTAL, 60L);
    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(2);
  }
}
