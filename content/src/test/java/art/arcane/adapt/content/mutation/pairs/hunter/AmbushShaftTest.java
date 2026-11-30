package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Excavation, second ability: Ambush Shaft ramps fast from below ground. */
class AmbushShaftTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "excavation", SkillExcavation.class);
    hunter.mutateOnly();
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 3);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHitFromAShaftLandsTwoStacks() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    cover();

    assertThat(stacksAfterOneHit()).isEqualTo(2);
  }

  @Test
  void theTopLevelLandsFour() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    cover();

    assertThat(stacksAfterOneHit()).isEqualTo(4);
  }

  @Test
  void aHitInTheOpenLandsOne() {
    hunter.relearn(AbilitySlot.SECOND, 3);

    assertThat(stacksAfterOneHit()).isEqualTo(1);
  }

  private void cover() {
    hunter.bench.world.set(new BlockPos(0, SignatureBench.Y + 3, 0), FakeBlockState.of("dirt"));
  }

  private int stacksAfterOneHit() {
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    hunter.hit(zombie, 2D);
    return apex.ramps.stacks(hunter.bench.player.uuid(), zombie.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }
}
