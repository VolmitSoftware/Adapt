package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** TragOul leading Architect, second ability: Seeping Pain drains mobs hunting you from behind placed blocks. */
class SeepingPainTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private OverflowHealMob hunter;
  private double drain;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillArchitect.class));
    drain = OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3).getDrainDamage(3);
    hunter = OverflowHealBench.hunter(bench, 6.5D, 0.5D);
    hunter.setTarget(bench.player);
    for (int y = SignatureBench.Y; y <= SignatureBench.Y + 2; y++) {
      bench.world.set(new BlockPos(3, y, 0), FakeBlockState.of("stone"));
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHunterBehindYourWallIsDrained() {
    bench.ability("tragoul", "architect", AbilitySlot.SECOND, 1);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    assertThat(bench.handler("tragoul", "architect", AbilitySlot.SECOND, SeepingPain.class)).isNotNull();
    placedWall(() -> {
      OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, -1.5D, 0.5D), 2D);
      bench.advance(3);
    });

    assertThat(hunter.health()).isCloseTo(20D - drain, within(1.0E-9D));
  }

  @Test
  void naturalStoneIsNoWallOfYours() {
    bench.ability("tragoul", "architect", AbilitySlot.SECOND, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, -1.5D, 0.5D), 2D);
    bench.advance(3);

    assertThat(hunter.health()).isEqualTo(20D);
  }

  @Test
  void aPlayerWhoHasNotLearnedItDrainsNoOneBehindWalls() {
    bench.kit.mutate("tragoul", "architect");
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    placedWall(() -> {
      OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, -1.5D, 0.5D), 2D);
      bench.advance(3);
    });

    assertThat(hunter.health()).isEqualTo(20D);
  }

  /** Marks the wall at x 3 as placed by a player while {@code hit} runs. */
  private void placedWall(Runnable hit) {
    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class)))
          .thenAnswer((InvocationOnMock call) -> call.<BlockRef>getArgument(0).x() == 3);
      hit.run();
    }
  }
}
