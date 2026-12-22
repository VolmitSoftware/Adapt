package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SowingGolemsTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillHerbalism.class;
  }

  @Override
  String partner() {
    return "herbalism";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aHarvesterPlantsEmptyFarmlandWithSeedsFromHome() {
    learn(1);
    assertThat(handler(SowingGolems.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.HARVESTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    FakeItem seeds = FakeItem.of("wheat_seeds");
    seeds.setAmount(8);
    chest.setItem(0, seeds);
    for (int x = 0; x < 6; x++) {
      bench.world.set(x, SignatureBench.Y - 1, 3, "farmland");
    }

    done(golem, "harvest", 2, 3);

    int planted = 0;
    for (int x = 0; x < 6; x++) {
      planted += bench.world.blockAt(new BlockPos(x, SignatureBench.Y, 3)).type().equals(Id.minecraft("wheat")) ? 1 : 0;
    }
    assertThat(planted).isEqualTo(6);
    assertThat(chest.contains(Id.minecraft("wheat_seeds"), 2)).isTrue();
    assertThat(chest.contains(Id.minecraft("wheat_seeds"), 3)).isFalse();
  }

  @Test
  void withoutSeedsNothingIsPlanted() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.HARVESTER, 3.5D, 0.5D);
    rig.homeChest(golem, 8, 8);
    bench.world.set(2, SignatureBench.Y - 1, 3, "farmland");

    done(golem, "harvest", 2, 3);

    assertThat(bench.world.blockAt(new BlockPos(2, SignatureBench.Y, 3)).isAir()).isTrue();
  }

  private void done(GolemRig.Golem golem, String type, int x, int z) {
    GolemTask task = GolemTask.builder(type, GolemTarget.block(bench.world.uid(), x, SignatureBench.Y, z)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
