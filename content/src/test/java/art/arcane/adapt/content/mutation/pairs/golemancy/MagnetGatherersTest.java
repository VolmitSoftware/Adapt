package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MagnetGatherersTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillRift.class;
  }

  @Override
  String partner() {
    return "rift";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aWorkingGathererPullsNearbyDropsToItself() {
    learn(1);
    MagnetGatherers magnet = handler(MagnetGatherers.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeItemEntity drop = bench.world.add(new FakeItemEntity(new Loc(bench.world, 6.5D, SignatureBench.Y, 0.5D), FakeItem.of("cobblestone")));

    magnet.pulse(bench.player);
    bench.advance(2);

    assertThat(drop.velocity().x()).isNegative();
  }

  @Test
  void dropsOutOfReachStayPut() {
    learn(1);
    MagnetGatherers magnet = handler(MagnetGatherers.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeItemEntity drop = bench.world.add(new FakeItemEntity(new Loc(bench.world, 12.5D, SignatureBench.Y, 0.5D), FakeItem.of("cobblestone")));

    magnet.pulse(bench.player);
    bench.advance(2);

    assertThat(drop.velocity().x()).isZero();
  }
}
