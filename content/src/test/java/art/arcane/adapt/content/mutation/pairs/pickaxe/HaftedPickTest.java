package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Axes, third ability: Hafted Pick cleaves cave pests beside the one hit. */
class HaftedPickTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving first;
  private FakeLiving second;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAxes.class));
    bench.kit.mutate("pickaxe", "axes");
    PickaxeKit.pickaxe(bench);
    first = pest(0.5D, 2.5D);
    second = pest(1.2D, 3.2D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitOnASilverfishStrikesTheOneBesideIt() {
    bench.kit.learn("pickaxe", "axes", AbilitySlot.THIRD, 1);

    bench.kit.hit(bench.player, first, 4D, false);

    assertThat(second.damageTaken()).isCloseTo(1.2D, Offset.offset(1.0E-6D));
  }

  @Test
  void withoutTheAbilityOnlyTheTargetIsHit() {
    bench.kit.hit(bench.player, first, 4D, false);

    assertThat(second.damageTaken()).isZero();
  }

  private FakeLiving pest(double x, double z) {
    FakeLiving pest = new FakeLiving(Id.minecraft("silverfish"), new Loc(bench.world, x, 61D, z));
    pest.trait(EntityTrait.MONSTER);
    return bench.world.add(pest);
  }
}
