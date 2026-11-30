package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Kinetics, third ability: Featherbound Boots weights Feather Falling on mace landings. */
class FeatherboundBootsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void featherFallingFourCountsHalfAgainAtTheFirstLevel() {
    bench.ability("enchanting", "kinetics", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "kinetics", AbilitySlot.THIRD, FeatherboundBoots.class)).isNotNull();
    gear(true);

    assertThat(Moves.hurt(bench, bench.player, DamageCause.FALL, "fall", 10D).damage()).isCloseTo(7.6D, within(1.0E-9D));
  }

  @Test
  void theTopLevelCountsItTwoAndAHalfTimes() {
    bench.ability("enchanting", "kinetics", AbilitySlot.THIRD, 3);
    gear(true);

    assertThat(Moves.hurt(bench, bench.player, DamageCause.FALL, "fall", 10D).damage()).isCloseTo(2.8D, within(1.0E-9D));
  }

  @Test
  void withoutAMaceTheFallIsWhole() {
    bench.ability("enchanting", "kinetics", AbilitySlot.THIRD, 3);
    gear(false);

    assertThat(Moves.hurt(bench, bench.player, DamageCause.FALL, "fall", 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  private void gear(boolean mace) {
    bench.player.setEquipment(EquipmentSlot.FEET, FakeItem.tool("iron_boots", 195).enchant("feather_falling", 4));
    bench.player.holding(mace ? FakeItem.tool("mace", 500) : FakeItem.tool("iron_sword", 250));
  }
}
