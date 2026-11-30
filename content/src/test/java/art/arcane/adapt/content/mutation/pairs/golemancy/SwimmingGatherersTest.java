package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SwimmingGatherersTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillSeaborne.class;
  }

  @Override
  String partner() {
    return "seaborne";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aGathererDrawsInDropsFloatingInWater() {
    learn(1);
    SwimmingGatherers swimmers = handler(SwimmingGatherers.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeItemEntity wet = bench.world.add(new FakeItemEntity(new Loc(bench.world, 7.5D, SignatureBench.Y, 0.5D), FakeItem.of("cod")));
    wet.setInWater(true);
    FakeItemEntity dry = bench.world.add(new FakeItemEntity(new Loc(bench.world, 7.5D, SignatureBench.Y, 1.5D), FakeItem.of("cod")));

    swimmers.pulse(bench.player);
    bench.advance(2);

    assertThat(wet.velocity().x()).isNegative();
    assertThat(dry.velocity().x()).isZero();
  }
}
