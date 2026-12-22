package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Nether, first ability: Skull Arrow carries a wither skull burst on a full draw. */
class SkullArrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillNether.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("wither_skeleton_skull"), 2));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSpectralBurstWithersACrowdWithoutSpendingAnOffhandItem() {
    bench.ability("ranged", "nether", AbilitySlot.FIRST, 3);
    bench.player.inventory().setOffHand(FakeItem.of("torch"));
    FakeLiving other = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 8.5D);
    archery.hit(archery.loose(), zombie, 3D);
    assertThat(zombie.effect(Id.minecraft("wither")).durationTicks()).isEqualTo(120);
    assertThat(other.hasEffect(Id.minecraft("wither"))).isTrue();
    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("torch"));
  }

  @Test
  void aFullDrawWithersWhatItHitsAndSpendsTheSkull() {
    bench.ability("ranged", "nether", AbilitySlot.FIRST, 1);

    archery.hit(archery.loose(), zombie, 3D);

    assertThat(zombie.effect(Id.minecraft("wither")).durationTicks()).isEqualTo(100);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
  }

  @Test
  void theTopLevelWithersForTheFullSkull() {
    bench.ability("ranged", "nether", AbilitySlot.FIRST, 3);

    archery.hit(archery.loose(), zombie, 3D);

    assertThat(zombie.effect(Id.minecraft("wither")).durationTicks()).isEqualTo(200);
  }

  @Test
  void aWeakDrawCarriesNoSkull() {
    bench.ability("ranged", "nether", AbilitySlot.FIRST, 3);

    archery.hit(archery.loose(0.5F, new Vec3(0D, 0D, 1D)), zombie, 3D);

    assertThat(zombie.hasEffect(Id.minecraft("wither"))).isFalse();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(2);
  }
}
