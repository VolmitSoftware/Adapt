package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RunnerGolemTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillArchitect.class;
  }

  @Override
  String partner() {
    return "architect";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void placingYourLastBlockBringsAStackFromAGatherer() {
    learn(1);
    assertThat(handler(RunnerGolem.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 6.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(32);
    chest.setItem(0, stone);

    place(FakeItem.of("stone"));

    assertThat(chest.contains(Id.minecraft("stone"), 1)).isFalse();
    assertThat(bench.count(Id.minecraft("stone"))).isGreaterThanOrEqualTo(32);
  }

  @Test
  void placingFromAFullStackBringsNothing() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 6.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(32);
    chest.setItem(0, stone);
    FakeItem hand = FakeItem.of("stone");
    hand.setAmount(10);

    place(hand);

    assertThat(chest.contains(Id.minecraft("stone"), 32)).isTrue();
  }

  private void place(FakeItem hand) {
    BlockPos at = new BlockPos(1, SignatureBench.Y, 2);
    bench.world.set(at.x(), at.y(), at.z(), "stone");
    bench.adapt.post(new BlockPlaceEvent(bench.player, bench.world.blockAt(at), FakeBlockState.of("air"), null, hand, Hand.MAIN_HAND));
    bench.advance(1);
  }
}
