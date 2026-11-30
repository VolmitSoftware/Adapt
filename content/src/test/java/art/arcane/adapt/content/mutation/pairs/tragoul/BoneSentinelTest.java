package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/**
 * TragOul leading Architect, third ability: Bone Sentinel asks the pack for a sentinel where a servant rose on your
 * build. The fake world cannot spawn a real skeleton, so the tests see the pack's spawn request.
 */
class BoneSentinelTest {
  private MockedStatic<XpProvenance> provenance;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillArchitect.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aServantRaisedOnYourBuildIsRaisedAgainAsASentinel() {
    bench.ability("tragoul", "architect", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("tragoul", "architect", AbilitySlot.THIRD, BoneSentinel.class)).isNotNull();
    standOnPlaced(true);

    servants.raise();

    assertThat(sentinelRequests()).isEqualTo(1);
  }

  @Test
  void aServantThatNeverExpiresHoldsYourBuildAsASentinel() {
    bench.ability("tragoul", "architect", AbilitySlot.THIRD, 1);
    servants.permanent = true;
    standOnPlaced(true);

    ServantTestRaise.ServantTestMob servant = servants.raise();

    assertThat(servants.pack.order(servant).mode()).isEqualTo(ServantOrder.Mode.HOLD);
    assertThat(servant.isValid()).isTrue();
  }

  @Test
  void aServantRaisedOnNaturalGroundStaysAFollower() {
    bench.ability("tragoul", "architect", AbilitySlot.THIRD, 3);
    standOnPlaced(false);

    servants.raise();

    assertThat(sentinelRequests()).isZero();
  }

  private void standOnPlaced(boolean placed) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("stone_bricks"));
    provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS);
    provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenAnswer(invocation ->
        placed && ((BlockRef) invocation.getArgument(0)).pos().equals(new BlockPos(0, SignatureBench.Y - 1, 0)));
  }

  @AfterEach
  void closeProvenance() {
    if (provenance != null) {
      provenance.close();
    }
  }

  private int sentinelRequests() {
    int requests = 0;
    for (EntityRef entity : bench.world.entities()) {
      if (!servants.raised.contains(entity)
          && bench.player.uuid().equals(TragoulSkeletalServant.getServantOwnerId(entity))) {
        requests++;
      }
    }
    return requests;
  }
}
