package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.content.adaptation.crafting.upgraded.FieldWorkshop;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.ThrowingPresentation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Crafting, first ability: Field Dressing converts kill drops on the spot. */
class FieldDressingTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "crafting", SkillCrafting.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void twoRottenFleshBecomeLeatherAtTheFirstLevel() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("crafting", FieldWorkshop.class, 1);

    hunter.kill(hunter.zombie(0.5D, 2.5D), new FakeItem(Id.minecraft("rotten_flesh"), 3));

    assertThat(hunter.count("leather")).isEqualTo(2);
    assertThat(hunter.count("rotten_flesh")).isEqualTo(1);
  }

  @Test
  void aFailedFlyInStillTradesTheRawDropForItsProductAndStartsTheCooldown() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("crafting", FieldWorkshop.class, 1);
    FieldDressing dressing = hunter.bench.handler("hunter", "crafting", FieldDressing.class);
    PairCooldowns.set(dressing, 60_000L);
    RuntimeException failure = ThrowingPresentation.install(FlyInPort.class);

    hunter.kill(hunter.zombie(0.5D, 2.5D), new FakeItem(Id.minecraft("rotten_flesh"), 3));

    assertThat(hunter.count("leather")).isEqualTo(2);
    assertThat(hunter.count("rotten_flesh")).isEqualTo(1);
    assertThat(hunter.bench.ready(dressing)).isFalse();
    assertThat(hunter.bench.platform.log().errors()).contains(failure);
  }

  @Test
  void theTopLevelGrindsEightBonesAndStringByFours() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.upgrade("crafting", FieldWorkshop.class, 1);

    hunter.kill(hunter.zombie(0.5D, 2.5D), new FakeItem(Id.minecraft("bone"), 5), new FakeItem(Id.minecraft("string"), 4));

    assertThat(hunter.count("bone_meal")).isEqualTo(15);
    assertThat(hunter.count("white_wool")).isEqualTo(0);
    assertThat(hunter.count("string")).isEqualTo(4);
  }

  @Test
  void withoutFieldWorkshopDropsStayRaw() {
    hunter.learn(AbilitySlot.FIRST, 3);

    hunter.kill(hunter.zombie(0.5D, 2.5D), new FakeItem(Id.minecraft("rotten_flesh"), 3));

    assertThat(hunter.count("leather")).isZero();
  }
}
