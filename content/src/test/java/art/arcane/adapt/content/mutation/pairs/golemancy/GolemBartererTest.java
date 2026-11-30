package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GolemBartererTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillNether.class;
  }

  @Override
  String partner() {
    return "nether";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void aGolemWithGoldTossesAnIngotToANearbyPiglin() {
    learn(1);
    GolemBarterer barterer = handler(GolemBarterer.class);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    FakeItem gold = FakeItem.of("gold_ingot");
    gold.setAmount(4);
    chest.setItem(0, gold);
    mob("piglin", 6.5D, 0.5D);

    barterer.pulse(bench.player);
    bench.advance(2);

    assertThat(chest.contains(Id.minecraft("gold_ingot"), 4)).isFalse();
    assertThat(bench.count(Id.minecraft("gold_ingot"))).isGreaterThanOrEqualTo(1);
  }

  @Test
  void withNoPiglinNearTheGoldStaysHome() {
    learn(3);
    GolemBarterer barterer = handler(GolemBarterer.class);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    chest.setItem(0, FakeItem.of("gold_ingot"));

    barterer.pulse(bench.player);
    bench.advance(2);

    assertThat(chest.contains(Id.minecraft("gold_ingot"), 1)).isTrue();
  }
}
