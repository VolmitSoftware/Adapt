package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Stormshot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillUnarmed;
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
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Unarmed, third ability: Bare Draw grows the Heavy Draw bonus while unarmored. */
class BareDrawTest {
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
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCloseDrawPunchesTheAttackerAwayEvenInArmor() {
    bench.ability("ranged", "unarmed", AbilitySlot.THIRD, 3);
    FakeLiving near = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 3.5D);
    bench.player.setEquipment(EquipmentSlot.CHEST, new FakeItem(Id.minecraft("iron_chestplate"), 1).armor(EquipmentSlot.CHEST, 6D, 0D));
    assertThat(archery.hit(archery.loose(), near, 4D).damage()).isEqualTo(11D);
    bench.advance(2);
    assertThat(near.velocity().z()).isGreaterThan(1D);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    assertThat(archery.hit(archery.loose(), near, 4D).damage()).isEqualTo(4D);
  }

  @Test
  void anUnarmoredStormshotArrowGainsPartOfItsBonusAgain() {
    bench.ability("ranged", "unarmed", AbilitySlot.THIRD, 1);
    Stormshot storm = bench.upgrade("ranged", Stormshot.class, 1);
    double bare = archery.hit(archery.loose(), zombie, 4D).damage();
    bench.kit.learn("ranged", "unarmed", AbilitySlot.THIRD, 0);

    double plain = archery.hit(archery.loose(), zombie, 4D).damage();

    assertThat(bare).isCloseTo(plain * (1D + (storm.getDamageBonus(1) * 0.1D)), within(1.0E-9D));
  }

  @Test
  void armorTakesTheGrowthAway() {
    bench.ability("ranged", "unarmed", AbilitySlot.THIRD, 3);
    bench.upgrade("ranged", Stormshot.class, 1);
    bench.player.setEquipment(EquipmentSlot.CHEST, new FakeItem(Id.minecraft("iron_chestplate"), 1).armor(EquipmentSlot.CHEST, 6D, 0D));
    double armored = archery.hit(archery.loose(), zombie, 4D).damage();
    bench.kit.learn("ranged", "unarmed", AbilitySlot.THIRD, 0);

    assertThat(archery.hit(archery.loose(), zombie, 4D).damage()).isCloseTo(armored, within(1.0E-9D));
  }

  @Test
  void aLightArrowGetsNothing() {
    bench.ability("ranged", "unarmed", AbilitySlot.THIRD, 3);

    assertThat(archery.hit(archery.loose(), zombie, 4D).damage()).isEqualTo(4D);
  }
}
