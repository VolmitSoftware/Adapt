package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.DeepFortune;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeContainer;

import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FortuneAnglersTest extends GolemAbilityTest {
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
    return AbilitySlot.FIRST;
  }

  @Test
  void anAnglerRollsAnExtraCatchWithYourFishersFantasy() {
    learn(1);
    FortuneAnglers anglers = handler(FortuneAnglers.class);
    anglers.getConfig().chancePerFantasyLevel = 10D;
    rig.learn("seaborne", DeepFortune.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.ANGLER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);

    done(golem, "fish", 3, 3);

    assertThat(chest.contents().stream().anyMatch((ItemRef item) -> item != null && !item.isEmpty())).isTrue();
    assertThat(anglers.waitMultiplier(golem.handle())).isCloseTo(0.9D, within(1.0E-9D));
  }

  @Test
  void withoutFishersFantasyNoExtraCatchComes() {
    learn(3);
    FortuneAnglers anglers = handler(FortuneAnglers.class);
    anglers.getConfig().chancePerFantasyLevel = 10D;
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.ANGLER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);

    done(golem, "fish", 3, 3);

    assertThat(chest.contents().stream().anyMatch((ItemRef item) -> item != null && !item.isEmpty())).isFalse();
    assertThat(anglers.waitMultiplier(golem.handle())).isEqualTo(1D);
  }

  private void done(GolemRig.Golem golem, String type, int x, int z) {
    GolemTask task = GolemTask.builder(type, GolemTarget.block(bench.world.uid(), x, SignatureBench.Y, z)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
