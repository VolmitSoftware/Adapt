package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Agility, third ability: Lightfoot Blessing follows a big enchant with lighter landings. */
class LightfootBlessingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aThreeLevelEnchantCutsFallsByAThirdAtTheFirstLevel() {
    bench.ability("enchanting", "agility", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "agility", AbilitySlot.THIRD, LightfootBlessing.class)).isNotNull();

    Moves.enchant(bench, FakeItem.tool("iron_sword", 250), 2, 3, Map.of(Id.minecraft("sharpness"), 2));

    assertThat(Moves.hurt(bench, bench.player, DamageCause.FALL, "fall", 10D).damage()).isCloseTo(7D, within(1.0E-9D));
    assertThat(bench.player.hasEffect(Id.minecraft("jump_boost"))).isTrue();
  }

  @Test
  void theTopLevelCutsSevenTenths() {
    bench.ability("enchanting", "agility", AbilitySlot.THIRD, 3);

    Moves.enchant(bench, FakeItem.tool("iron_sword", 250), 2, 30, Map.of(Id.minecraft("sharpness"), 4));

    assertThat(Moves.hurt(bench, bench.player, DamageCause.FALL, "fall", 10D).damage()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aCheapEnchantGivesNoBlessing() {
    bench.ability("enchanting", "agility", AbilitySlot.THIRD, 3);

    Moves.enchant(bench, FakeItem.tool("iron_sword", 250), 0, 2, Map.of(Id.minecraft("sharpness"), 1));

    assertThat(Moves.hurt(bench, bench.player, DamageCause.FALL, "fall", 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }
}
