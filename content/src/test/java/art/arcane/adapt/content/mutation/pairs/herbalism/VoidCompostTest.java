package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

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
  void anIncompleteMeasureAndNamedSeedsStayInTheChest() {
    learn(3);
    FakeItem named = new FakeItem(SEEDS, 20);
    named.setDisplayName("Planting reserve");
    bench.player.enderChest().setItem(0, named);
    bench.player.enderChest().setItem(1, new FakeItem(SEEDS, 5));
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    HerbalismG4Tests.click(bench, composter);
    assertThat(bench.player.enderChest().item(0).amount()).isEqualTo(20);
    assertThat(bench.player.enderChest().item(1).amount()).isEqualTo(1);
    assertThat(HerbalismG4Parts.level(composter)).isEqualTo(2);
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

  @Test
  void theCueNamesUpToThreeTakenItemsAndThePlayerToBinDirection() {
    learn(3);
    bench.player.enderChest().setItem(0, new FakeItem(SEEDS, 2));
    bench.player.enderChest().addItem(new FakeItem(Id.minecraft("carrot"), 2));
    bench.player.enderChest().addItem(new FakeItem(Id.minecraft("potato"), 2));
    bench.player.enderChest().addItem(new FakeItem(Id.minecraft("beetroot"), 2));
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      HerbalismG4Tests.click(bench, composter);

      assertThat(spy.named("void_compost")).singleElement().satisfies((HerbalismCueSpy.Sent sent) -> {
        assertThat(sent.args().id("item0", null)).isEqualTo(SEEDS);
        assertThat(sent.args().id("item1", null)).isEqualTo(Id.minecraft("carrot"));
        assertThat(sent.args().id("item2", null)).isEqualTo(Id.minecraft("potato"));
        assertThat(sent.args().has("item3")).isFalse();
        assertThat(sent.args().has("taken")).isFalse();
        Vec3 toBin = composter.center().position().subtract(bench.player.location().position());
        Vec3 direction = sent.args().vector("direction", null);
        assertThat(direction.y()).isZero();
        assertThat(direction.x() * toBin.x() + direction.z() * toBin.z()).isPositive();
        assertThat(Math.hypot(direction.x(), direction.z())).isCloseTo(1D, within(1E-9D));
      });
      assertThat(spy.sent("compost_fill")).isFalse();
    }
  }

  private void learn(int level) {
    bench.ability("herbalism", "rift", AbilitySlot.SECOND, level);
    assertThat(bench.handler("herbalism", "rift", AbilitySlot.SECOND, VoidCompost.class)).isNotNull();
    bench.upgrade("herbalism", HarvestMoon.class, 3);
  }
}
