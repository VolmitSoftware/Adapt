package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Hunter, first ability: Forager's Edge turns your own harvest into Strength and Speed. */
class ForagersEdgeTest {
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void eatingACarrotYouHarvestedGrantsStrengthAndSpeed() {
    bench.ability("herbalism", "hunter", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("herbalism", "hunter", AbilitySlot.FIRST, ForagersEdge.class)).isNotNull();
    harvestCarrots(2);

    HerbalismG1Fixtures.eat(bench, "carrot");

    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(100);
    assertThat(bench.player.hasEffect(SPEED)).isTrue();
  }

  @Test
  void theTopLevelBoostLastsLongerAndOnlyOncePerMinute() {
    bench.ability("herbalism", "hunter", AbilitySlot.FIRST, 3);
    harvestCarrots(2);

    HerbalismG1Fixtures.eat(bench, "carrot");
    bench.player.removeEffect(STRENGTH);
    HerbalismG1Fixtures.eat(bench, "carrot");

    assertThat(bench.player.hasEffect(STRENGTH)).isFalse();
    assertThat(bench.handler("herbalism", "hunter", AbilitySlot.FIRST, ForagersEdge.class).getConfig().buffMillisByLevel[2])
        .isEqualTo(15_000L);
  }

  @Test
  void foodYouDidNotHarvestGrantsNothing() {
    bench.ability("herbalism", "hunter", AbilitySlot.FIRST, 3);

    HerbalismG1Fixtures.eat(bench, "carrot");

    assertThat(bench.player.hasEffect(STRENGTH)).isFalse();
  }

  private void harvestCarrots(int amount) {
    ItemEntityRef dropped = bench.world.dropItem(new Vec3(0.5D, 61D, 3.5D), new FakeItem(Id.minecraft("carrot"), amount));
    bench.adapt.post(new BlockDropItemEvent(bench.player, bench.world.blockAt(new BlockPos(0, 61, 3)),
        FakeBlockState.of("carrots").with("age", "7"), List.of(dropped)));
  }
}
