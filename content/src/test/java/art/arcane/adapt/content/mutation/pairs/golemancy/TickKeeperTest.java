package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.golem.GolemWorkStatus;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;

import java.util.Map;

import static org.mockito.Mockito.when;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TickKeeperTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillChronos.class;
  }

  @Override
  String partner() {
    return "chronos";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void cropsBesideAWorkingGolemGrow() {
    learn(3);
    TickKeeper keeper = handler(TickKeeper.class);
    keeper.getConfig().radiusByLevel = new double[]{1D, 1D, 1D};
    keeper.getConfig().samplesPerGolem = 400;
    keeper.getConfig().growChance = 1D;
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    BlockPos crop = new BlockPos(3, SignatureBench.Y, 1);
    bench.world.set(crop, new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "0")));

    keeper.pulse(bench.player);
    bench.advance(2);

    assertThat(bench.world.blockAt(crop).state().age()).isPositive();
  }

  @Test
  void aWaitingGolemSpeedsNothing() {
    learn(3);
    TickKeeper keeper = handler(TickKeeper.class);
    keeper.getConfig().samplesPerGolem = 400;
    keeper.getConfig().growChance = 1D;
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    when(golem.handle().workStatus()).thenReturn(GolemWorkStatus.WAITING);
    BlockPos crop = new BlockPos(3, SignatureBench.Y, 1);
    bench.world.set(crop, new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "0")));

    keeper.pulse(bench.player);
    bench.advance(2);

    assertThat(bench.world.blockAt(crop).state().age()).isZero();
  }
}
