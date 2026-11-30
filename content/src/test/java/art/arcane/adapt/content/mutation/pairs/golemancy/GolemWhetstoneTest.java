package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GolemWhetstoneTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillSwords.class;
  }

  @Override
  String partner() {
    return "swords";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aCopperGolemAtHomeSharpensASwordThatThenHitsHarder() {
    learn(1);
    GolemWhetstone whetstone = handler(GolemWhetstone.class);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 5, 1);
    chest.setItem(0, FakeItem.of("iron_sword"));
    bench.world.set(4, SignatureBench.Y, 0, "grindstone");

    whetstone.pulse(bench.player);
    bench.player.holding(chest.item(0));
    FakeLiving zombie = mob("zombie", 1.5D, 0.5D);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(6.5D, within(1.0E-9D));
  }

  @Test
  void withoutAGrindstoneNothingIsSharpened() {
    learn(3);
    GolemWhetstone whetstone = handler(GolemWhetstone.class);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 5, 1);
    chest.setItem(0, FakeItem.of("iron_sword"));

    whetstone.pulse(bench.player);
    bench.player.holding(chest.item(0));
    FakeLiving zombie = mob("zombie", 1.5D, 0.5D);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isEqualTo(5D);
  }
}
