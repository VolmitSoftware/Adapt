package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Architect, third ability: Home Ground ramps faster on mobs standing on your blocks. */
class HomeGroundTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "architect", SkillArchitect.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHitOnYourGroundAddsAStack() {
    learn(1);
    place();

    assertThat(stacksAfterOneHit()).isEqualTo(2);
  }

  @Test
  void theTopLevelAddsTwo() {
    learn(3);
    place();

    assertThat(stacksAfterOneHit()).isEqualTo(3);
  }

  @Test
  void naturalGroundAddsNothing() {
    learn(3);

    assertThat(stacksAfterOneHit()).isEqualTo(1);
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.THIRD, level);
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 1);
  }

  private void place() {
    BlockPos under = new BlockPos(0, SignatureBench.Y - 1, 2);
    hunter.bench.world.set(under, FakeBlockState.of("bricks"));
    hunter.bench.adapt.post(new BlockPlaceEvent(hunter.bench.player, hunter.bench.world.blockAt(under),
        FakeBlockState.of("air"), hunter.bench.world.blockAt(0, SignatureBench.Y - 2, 2), FakeItem.of("bricks"),
        Hand.MAIN_HAND));
  }

  private int stacksAfterOneHit() {
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    hunter.hit(zombie, 2D);
    return apex.ramps.stacks(hunter.bench.player.uuid(), zombie.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }
}
