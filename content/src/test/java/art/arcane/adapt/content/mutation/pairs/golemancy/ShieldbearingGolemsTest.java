package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ShieldbearingGolemsTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillBlocking.class;
  }

  @Override
  String partner() {
    return "blocking";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void aGuardianWithAShieldAtHomeSendsTheShotBackAndWearsTheShield() {
    learn(3);
    assertThat(handler(ShieldbearingGolems.class)).isNotNull();
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(guardian, 4, 5);
    chest.setItem(0, FakeItem.tool("shield", 336));
    FakeLiving skeleton = mob("skeleton", 12.5D, 0.5D);

    assertThat(rig.shot(bench.player, skeleton, "arrow", 5D).isCancelled()).isTrue();
    assertThat(chest.item(0).damage()).isEqualTo(1);
  }

  @Test
  void withoutAShieldAtHomeTheShotLands() {
    learn(3);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    rig.homeChest(guardian, 4, 5);
    FakeLiving skeleton = mob("skeleton", 12.5D, 0.5D);

    assertThat(rig.shot(bench.player, skeleton, "arrow", 5D).isCancelled()).isFalse();
  }

  @Test
  void aGuardianOutOfReachCoversNothing() {
    learn(1);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 20.5D, 0.5D);
    rig.homeChest(guardian, 21, 5).setItem(0, FakeItem.tool("shield", 336));
    handler(ShieldbearingGolems.class).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    FakeLiving skeleton = mob("skeleton", 12.5D, 0.5D);

    assertThat(rig.shot(bench.player, skeleton, "arrow", 5D).isCancelled()).isFalse();
  }
}
