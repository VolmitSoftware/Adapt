package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Trag'Oul, third ability: Frail Shot weakens targets while you are wounded. */
class FrailShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillTragOul.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void twoFullDrawsSpreadFrailtyWithoutTheArcherTakingDamage() {
    bench.ability("ranged", "tragoul", AbilitySlot.THIRD, 3);
    FakeLiving other = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 8.5D);
    Id weakness = Id.minecraft("weakness");
    archery.hit(archery.loose(), zombie, 3D);
    assertThat(zombie.hasEffect(weakness)).isTrue();
    assertThat(other.hasEffect(weakness)).isFalse();
    archery.hit(archery.loose(), zombie, 3D);
    assertThat(other.effect(weakness).amplifier()).isEqualTo(1);
  }

  @Test
  void aWoundedArchersArrowLaysWeakness() {
    bench.ability("ranged", "tragoul", AbilitySlot.THIRD, 1);
    bench.player.setHealth(bench.player.maxHealth() * 0.4D);

    archery.hit(archery.loose(), zombie, 3D);

    assertThat(zombie.effect(Id.minecraft("weakness")).durationTicks()).isEqualTo(60);
  }

  @Test
  void theTopLevelWeakensLonger() {
    bench.ability("ranged", "tragoul", AbilitySlot.THIRD, 3);
    bench.player.setHealth(bench.player.maxHealth() * 0.4D);

    archery.hit(archery.loose(), zombie, 3D);

    assertThat(zombie.effect(Id.minecraft("weakness")).durationTicks()).isEqualTo(100);
  }

  @Test
  void aHealthyArcherNeedsAFullDraw() {
    bench.ability("ranged", "tragoul", AbilitySlot.THIRD, 3);

    archery.hit(archery.loose(0.5F, new art.arcane.adapt.platform.value.Vec3(0D, 0D, 1D)), zombie, 3D);

    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isFalse();
  }
}
