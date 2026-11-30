package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.testkit.FakeItems;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StonesetGolemsTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillDiscovery.class;
  }

  @Override
  String partner() {
    return "discovery";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aGolemAmongStoneGainsArmor() {
    learn(3);
    StonesetGolems stoneset = handler(StonesetGolems.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D);
    golem.mob().setAttributeBase(Attributes.ARMOR, 0D);
    ((FakeItems) bench.platform.host().items()).hardness("stone", 1.5F, 6F);
    for (int dx = -2; dx <= 2; dx++) {
      for (int dy = -2; dy <= 3; dy++) {
        for (int dz = -2; dz <= 2; dz++) {
          if (dx != 0 || dz != 0 || dy < 0 || dy > 2) {
            bench.world.set(5 + dx, SignatureBench.Y + dy, dz, "stone");
          }
        }
      }
    }

    stoneset.pulse(bench.player);
    bench.advance(2);

    assertThat(golem.mob().attributeValue(Attributes.ARMOR)).isPositive();
  }

  @Test
  void aGolemInTheOpenGainsNothing() {
    learn(3);
    StonesetGolems stoneset = handler(StonesetGolems.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D);
    golem.mob().setAttributeBase(Attributes.ARMOR, 0D);

    stoneset.pulse(bench.player);
    bench.advance(2);

    assertThat(golem.mob().attributeValue(Attributes.ARMOR)).isZero();
  }
}
