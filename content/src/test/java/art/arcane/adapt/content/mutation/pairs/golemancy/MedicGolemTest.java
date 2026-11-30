package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MedicGolemTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillBrewing.class;
  }

  @Override
  String partner() {
    return "brewing";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aGuardianThrowsHealingFromItsChestWhenYouDropLow() {
    learn(1);
    MedicGolem medic = handler(MedicGolem.class);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(guardian, 4, 5);
    chest.setItem(0, splash("healing"));
    bench.player.setHealth(4D);

    medic.pulse(bench.player);
    bench.advance(2);

    assertThat(bench.player.health()).isEqualTo(8D);
    assertThat(chest.item(0) == null || chest.item(0).isEmpty()).isTrue();
  }

  @Test
  void atFullHealthNoHealingIsThrown() {
    learn(3);
    MedicGolem medic = handler(MedicGolem.class);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(guardian, 4, 5);
    chest.setItem(0, splash("healing"));

    medic.pulse(bench.player);
    bench.advance(2);

    assertThat(chest.item(0).amount()).isEqualTo(1);
  }

  private static FakeItem splash(String potion) {
    FakeItem item = FakeItem.of("splash_potion");
    item.setPotionContents(PotionContents.of(Id.minecraft(potion)));
    return item;
  }
}
