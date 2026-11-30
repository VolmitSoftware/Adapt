package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Rift, second ability: Void Compost feeds a Compost Cascade from your ender chest. */
class VoidCompostTest {
  private static final Id SEEDS = Id.minecraft("wheat_seeds");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillRift.class));
    bench.player.enderChest().addItem(new FakeItem(SEEDS, 64));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCascadeDrawsSixteenSeedsFromTheEnderChestAtTheFirstLevel() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);

    HerbalismG4Tests.click(bench, composter);

    assertThat(bench.player.enderChest().contains(SEEDS, 48)).isTrue();
    assertThat(bench.player.enderChest().contains(SEEDS, 49)).isFalse();
    assertThat(HerbalismG4Parts.level(composter)).isPositive();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelDrawsSixtyFour() {
    learn(3);

    HerbalismG4Tests.click(bench, HerbalismG4Tests.composter(bench, 0));

    assertThat(bench.player.enderChest().contains(SEEDS, 1)).isFalse();
  }

  @Test
  void withoutTheCascadeTheChestIsLeftAlone() {
    bench.ability("herbalism", "rift", AbilitySlot.SECOND, 3);

    HerbalismG4Tests.click(bench, HerbalismG4Tests.composter(bench, 0));

    assertThat(bench.player.enderChest().contains(SEEDS, 64)).isTrue();
  }

  private void learn(int level) {
    bench.ability("herbalism", "rift", AbilitySlot.SECOND, level);
    assertThat(bench.handler("herbalism", "rift", AbilitySlot.SECOND, VoidCompost.class)).isNotNull();
    bench.upgrade("herbalism", HarvestMoon.class, 3);
  }
}
