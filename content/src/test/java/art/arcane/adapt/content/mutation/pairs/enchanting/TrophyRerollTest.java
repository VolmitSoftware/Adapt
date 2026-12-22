package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Hunter, second ability: Trophy Reroll pays Offer Reroll in trophy materials. */
class TrophyRerollTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aNamedBoneNeverPaysForAReroll() {
    bench.ability("enchanting", "hunter", AbilitySlot.SECOND, 3);
    FakeItem bone = FakeItem.of("bone");
    bone.setDisplayName("Lucky bone");
    bench.player.inventory().setItem(5, bone);
    int seed = bench.player.enchantmentSeed();
    assertThat(Moves.sneakClickTable(bench).isCancelled()).isFalse();
    assertThat(bench.player.enchantmentSeed()).isEqualTo(seed);
    assertThat(bench.count(Id.minecraft("bone"))).isOne();
  }

  @Test
  void threeBonesRerollTheTableAtTheFirstLevel() {
    bench.ability("enchanting", "hunter", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "hunter", AbilitySlot.SECOND, TrophyReroll.class)).isNotNull();
    bench.player.inventory().setItem(5, new FakeItem(Id.minecraft("bone"), 5));
    int seed = bench.player.enchantmentSeed();

    assertThat(Moves.sneakClickTable(bench).isCancelled()).isTrue();

    assertThat(bench.player.enchantmentSeed()).isNotEqualTo(seed);
    assertThat(bench.count(Id.minecraft("bone"))).isEqualTo(2);
  }

  @Test
  void theTopLevelTakesOneString() {
    bench.ability("enchanting", "hunter", AbilitySlot.SECOND, 3);
    bench.player.inventory().setItem(5, new FakeItem(Id.minecraft("string"), 5));

    Moves.sneakClickTable(bench);

    assertThat(bench.count(Id.minecraft("string"))).isEqualTo(4);
  }

  @Test
  void otherItemsDoNotPay() {
    bench.ability("enchanting", "hunter", AbilitySlot.SECOND, 3);
    bench.player.inventory().setItem(5, new FakeItem(Id.minecraft("dirt"), 64));

    assertThat(Moves.sneakClickTable(bench).isCancelled()).isFalse();
  }
}
