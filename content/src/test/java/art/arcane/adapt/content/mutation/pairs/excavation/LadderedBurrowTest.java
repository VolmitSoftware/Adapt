package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillExcavation;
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

/** Excavation leading Architect, second ability: Laddered Burrow lines a Burrow shaft with ladders. */
class LadderedBurrowTest {
  private static final Id LADDER = Id.minecraft("ladder");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillArchitect.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    FakeItem ladders = FakeItem.of("ladder");
    ladders.setAmount(16);
    bench.player.inventory().addItem(ladders);
    Ground.column(bench, 0, 0, 60, 55, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstLevelLinesFourLaddersUpTheWallFromTheBottom() {
    setUp(1);
    assertThat(bench.handler("excavation", "architect", AbilitySlot.SECOND, LadderedBurrow.class)).isNotNull();

    burrow();

    for (int y = 55; y <= 58; y++) {
      assertThat(bench.world.blockAt(0, y, 0).type()).isEqualTo(LADDER);
    }
    assertThat(bench.world.blockAt(0, 59, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 55, 0).state().property("facing")).isEqualTo("south");
    assertThat(bench.count(LADDER)).isEqualTo(12);
  }

  @Test
  void theTopLevelCapsTheShaftWithATrapdoor() {
    setUp(3);
    bench.player.inventory().addItem(FakeItem.of("oak_trapdoor"));

    burrow();

    assertThat(bench.world.blockAt(0, 60, 0).type()).isEqualTo(Id.minecraft("oak_trapdoor"));
    assertThat(bench.world.blockAt(0, 59, 0).type()).isEqualTo(LADDER);
    assertThat(bench.count(Id.minecraft("oak_trapdoor"))).isZero();
  }

  @Test
  void anOffhandLadderCannotFillAShaftWithoutBeingSpent() {
    setUp(1);
    bench.player.inventory().removeItem(LADDER, 16);
    bench.player.inventory().setOffHand(FakeItem.of("ladder"));

    burrow();

    assertThat(bench.world.blockAt(0, 55, 0).isAir()).isTrue();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
  }

  @Test
  void noLaddersWithoutTheAbility() {
    setUp(0);

    burrow();

    assertThat(bench.world.blockAt(0, 55, 0).isAir()).isTrue();
    assertThat(bench.count(LADDER)).isEqualTo(16);
  }

  private void setUp(int level) {
    Ground.setUp(bench, "architect", AbilitySlot.SECOND, level, Map.of());
    Ground.landshaper(bench);
  }

  private void burrow() {
    Ground.sink(bench);
  }
}
