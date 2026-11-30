package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Nether, third ability: Withering Bash withers a bashed target per netherite piece. */
class WitheringBashTest {
  private static final Id WITHER = Id.minecraft("wither");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBashInTwoNetheritePiecesWithersForTwoSecondsAtTheFirstLevel() {
    shield.ability(AbilitySlot.THIRD, 1, WitheringBash.class);
    wear(EquipmentSlot.CHEST, "netherite_chestplate");
    wear(EquipmentSlot.HEAD, "netherite_helmet");
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);

    assertThat(target.effect(WITHER).durationTicks()).isEqualTo(40);
  }

  @Test
  void theTopLevelWithersLongerPerPiece() {
    shield.ability(AbilitySlot.THIRD, 3, WitheringBash.class);
    wear(EquipmentSlot.CHEST, "netherite_chestplate");
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);

    assertThat(target.effect(WITHER).durationTicks()).isEqualTo(40);
  }

  @Test
  void noNetheriteOrAPlainHitLeavesNoWither() {
    shield.ability(AbilitySlot.THIRD, 3, WitheringBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    shield.bash(target, 4D);
    assertThat(target.hasEffect(WITHER)).isFalse();

    wear(EquipmentSlot.CHEST, "netherite_chestplate");
    FakeLiving other = shield.zombie(1.5D, 2D);
    shield.bench.kit.hit(shield.bench.player, other, 4D, false);
    assertThat(other.hasEffect(WITHER)).isFalse();
  }

  private void wear(EquipmentSlot slot, String item) {
    shield.bench.player.setEquipment(slot, FakeItem.of(item));
  }
}
