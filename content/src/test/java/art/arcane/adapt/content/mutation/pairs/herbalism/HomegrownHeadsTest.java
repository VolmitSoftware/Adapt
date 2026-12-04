package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Golemancy, third ability: Homegrown Heads makes snow golems built from your own pumpkins tougher. */
class HomegrownHeadsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillGolemancy.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aGolemBuiltAfterHarvestingAPumpkinStartsWithAFifthMoreHealth() {
    learn(1);
    harvestPumpkin();

    FakeLiving golem = build();

    assertThat(golem.attributeBase(Attributes.MAX_HEALTH)).isCloseTo(4.8D, within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelAddsHalfAndEachGolemSpendsAPumpkin() {
    learn(3);
    harvestPumpkin();

    assertThat(build().attributeBase(Attributes.MAX_HEALTH)).isCloseTo(6D, within(1.0E-9D));
    assertThat(build().attributeBase(Attributes.MAX_HEALTH)).isEqualTo(4D);
  }

  @Test
  void aGolemStillJoiningTheWorldAtItsSpawnEventGainsHealthOnceItJoins() {
    learn(3);
    harvestPumpkin();

    FakeLiving golem = build(false);
    golem.setValid(true);
    bench.advance(1);

    assertThat(golem.attributeBase(Attributes.MAX_HEALTH)).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aPumpkinHarvestedBeforeARestartStillToughensAGolemBuiltAfterIt() {
    learn(3);
    harvestPumpkin();

    bench.restart();

    assertThat(build().attributeBase(Attributes.MAX_HEALTH)).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void whereItemsCarryComponentsAHarvestedPumpkinCountsWithoutBeingPlaced() {
    learn(3);
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public boolean registered() {
        return true;
      }
    });
    try {
      harvestPumpkin();

      assertThat(build().attributeBase(Attributes.MAX_HEALTH)).isCloseTo(6D, within(1.0E-9D));
    } finally {
      AdaptPorts.uninstall(DeclaredContent.class);
    }
  }

  @Test
  void withoutYourOwnPumpkinTheGolemIsPlain() {
    learn(3);

    assertThat(build().attributeBase(Attributes.MAX_HEALTH)).isEqualTo(4D);
  }

  private void learn(int level) {
    bench.ability("herbalism", "golemancy", AbilitySlot.THIRD, level);
    assertThat(bench.handler("herbalism", "golemancy", AbilitySlot.THIRD, HomegrownHeads.class)).isNotNull();
    bench.upgrade("golemancy", Forgemaster.class, 1);
  }

  private void harvestPumpkin() {
    BlockRef pumpkin = bench.world.blockAt(5, SignatureBench.Y, 5);
    bench.adapt.post(new BlockDropItemEvent(bench.player, pumpkin, FakeBlockState.of("pumpkin"), List.of()));
  }

  private FakeLiving build() {
    FakeLiving golem = build(true);
    bench.advance(1);
    return golem;
  }

  private FakeLiving build(boolean inWorld) {
    bench.world.set(new BlockPos(2, SignatureBench.Y + 2, 0), FakeBlockState.of("carved_pumpkin"));
    BlockRef head = bench.world.blockAt(2, SignatureBench.Y + 2, 0);
    bench.adapt.post(new BlockPlaceEvent(bench.player, head, FakeBlockState.of("air"), head.relative(0, -1, 0),
        new FakeItem(Id.minecraft("carved_pumpkin"), 1), Hand.MAIN_HAND));
    Loc at = new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving golem = bench.world.add(new FakeLiving(Id.minecraft("snow_golem"), at));
    golem.setAttributeBase(Attributes.MAX_HEALTH, 4D);
    golem.setHealth(4D);
    golem.setValid(inWorld);
    bench.adapt.post(new CreatureSpawnEvent(golem, at, CreatureSpawnEvent.Reason.BUILD_SNOWMAN));
    return golem;
  }
}
