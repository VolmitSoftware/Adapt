package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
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

/** Ranged leading Unarmed, second ability: Disarming Shot knocks the weapon out of a pinned mob's hand. */
class DisarmingShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillUnarmed.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, new FakeItem(Id.minecraft("iron_sword"), 1));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPinDisarmsReliablyAtFullRankUnderTheDefaults() {
    bench.ability("ranged", "unarmed", AbilitySlot.SECOND, 3);
    pin();
    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(2);
    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(bench.count(Id.minecraft("iron_sword"))).isEqualTo(1);
  }

  @Test
  void aSurePinningHitKnocksTheSwordLoose() {
    bench.ability("ranged", "unarmed", AbilitySlot.SECOND, 1);
    bench.handler("ranged", "unarmed", AbilitySlot.SECOND, DisarmingShot.class).getConfig().chanceByLevel[0] = 1D;
    pin();

    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(2);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(bench.count(Id.minecraft("iron_sword"))).isEqualTo(1);
  }

  @Test
  void aKnockedSwordDropsOnlyAtTheMobsDropChance() {
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, Float.MIN_VALUE);
    bench.ability("ranged", "unarmed", AbilitySlot.SECOND, 1);
    bench.handler("ranged", "unarmed", AbilitySlot.SECOND, DisarmingShot.class).getConfig().chanceByLevel[0] = 1D;
    pin();

    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(2);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(bench.count(Id.minecraft("iron_sword"))).isZero();
  }

  @Test
  void anUnpinnedHitKeepsTheSword() {
    bench.ability("ranged", "unarmed", AbilitySlot.SECOND, 3);
    bench.handler("ranged", "unarmed", AbilitySlot.SECOND, DisarmingShot.class).getConfig().chanceByLevel[2] = 1D;

    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(2);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("iron_sword"));
  }

  @Test
  void aZeroChanceNeverDisarms() {
    bench.ability("ranged", "unarmed", AbilitySlot.SECOND, 3);
    bench.handler("ranged", "unarmed", AbilitySlot.SECOND, DisarmingShot.class).getConfig().chanceByLevel[2] = 0D;
    pin();

    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(2);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("iron_sword"));
  }

  private void pin() {
    bench.upgrade("ranged", HuntersWeb.class, 1);
    AdaptAttributeService.get().applyTimed(zombie, RangedPinningShot.ID.toString(), "pin", Attributes.MOVEMENT_SPEED,
        -0.3D, AttributeOperation.ADD_MULTIPLIED_TOTAL, 60L);
  }
}
