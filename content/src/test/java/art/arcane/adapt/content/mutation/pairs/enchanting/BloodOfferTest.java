package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading TragOul, first ability: Blood Offer pays enchant levels in health. */
class BloodOfferTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aTableThatTakesNoExperienceSpendsNoBlood() {
    bench.ability("enchanting", "tragoul", AbilitySlot.FIRST, 3);
    CrimsonTide tide = bench.upgrade("tragoul", CrimsonTide.class, 3);
    tide.fillUndrained(bench.player, 6D);
    bench.player.setLevel(30);
    Moves.enchant(bench, FakeItem.tool("iron_sword", 250), 2, 20, Map.of(Id.minecraft("sharpness"), 3));
    bench.advance(2);
    assertThat(bench.player.level()).isEqualTo(30);
    assertThat(tide.blood(bench.player)).isEqualTo(6D);
  }

  @Test
  void storedBloodCanPayEvenAtTheHealthFloor() {
    bench.ability("enchanting", "tragoul", AbilitySlot.FIRST, 3);
    CrimsonTide tide = bench.upgrade("tragoul", CrimsonTide.class, 3);
    tide.fillUndrained(bench.player, 8D);
    bench.player.setHealth(2D);
    enchantTaking(3);
    assertThat(bench.player.level()).isEqualTo(30);
    assertThat(bench.player.health()).isEqualTo(2D);
    assertThat(tide.blood(bench.player)).isEqualTo(2D);
  }

  @Test
  void threeLevelsComeBackForNineHealthAtTheFirstLevel() {
    bench.ability("enchanting", "tragoul", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "tragoul", AbilitySlot.FIRST, BloodOffer.class)).isNotNull();
    bench.player.setHealth(20D);

    enchantTaking(3);

    assertThat(bench.player.level()).isEqualTo(30);
    assertThat(bench.player.health()).isCloseTo(11D, within(1.0E-9D));
  }

  @Test
  void theTopLevelCostsTwoHealthPerLevel() {
    bench.ability("enchanting", "tragoul", AbilitySlot.FIRST, 3);
    bench.player.setHealth(20D);

    enchantTaking(3);

    assertThat(bench.player.health()).isCloseTo(14D, within(1.0E-9D));
  }

  @Test
  void neverPaysBelowOneHeart() {
    bench.ability("enchanting", "tragoul", AbilitySlot.FIRST, 3);
    bench.player.setHealth(3D);

    enchantTaking(3);

    assertThat(bench.player.level()).isEqualTo(27);
    assertThat(bench.player.health()).isCloseTo(3D, within(1.0E-9D));
  }

  private void enchantTaking(int levels) {
    bench.player.setLevel(30);
    Moves.enchant(bench, FakeItem.tool("iron_sword", 250), levels - 1, 20, Map.of(Id.minecraft("sharpness"), 3));
    bench.player.setLevel(30 - levels);
    bench.advance(2);
  }
}
