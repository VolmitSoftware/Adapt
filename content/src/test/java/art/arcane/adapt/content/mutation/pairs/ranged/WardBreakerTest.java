package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Enchanting, second ability: Ward Breaker turns worn Protection into extra piercing damage. */
class WardBreakerTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillEnchanting.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, new FakeItem(Id.minecraft("iron_chestplate"), 1).enchant("protection", 4));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPiercingArrowIgnoresProtectionAndGainsDamagePerLevel() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 1);
    FakeProjectile arrow = archery.loose();
    arrow.setPierceLevel(1);

    double damage = archery.hit(arrow, zombie, 8.4D).damage();

    assertThat(damage).isCloseTo((8.4D / 0.84D) + 2D, within(1.0E-9D));
  }

  @Test
  void theTopLevelAddsAFullPointPerLevel() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 3);
    FakeProjectile arrow = archery.loose();
    arrow.setPierceLevel(2);

    assertThat(archery.hit(arrow, zombie, 8.4D).damage()).isCloseTo(14D, within(1.0E-9D));
  }

  @Test
  void anArrowThatDoesNotPierceChangesNothing() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 3);

    assertThat(archery.hit(archery.loose(), zombie, 8.4D).damage()).isEqualTo(8.4D);
  }
}
