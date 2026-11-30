package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;

import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GreenHandsTest extends GolemAbilityTest {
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
    return AbilitySlot.FIRST;
  }

  @Test
  void aWorkingHarvesterGrowsCropsWithYourGrowthAura() {
    learn(3);
    GreenHands hands = handler(GreenHands.class);
    hands.getConfig().auraRadius = 1;
    hands.getConfig().samplesPerGolem = 400;
    hands.getConfig().growChancePerAuraLevel = 1D;
    rig.learn("herbalism", Wildgrowth.class, 1);
    rig.golem(GolemBody.COPPER, GolemCoreType.HARVESTER, 3.5D, 0.5D);
    BlockPos crop = new BlockPos(3, SignatureBench.Y, 1);
    bench.world.set(crop, new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "0")));

    hands.pulse(bench.player);
    bench.advance(2);

    assertThat(bench.world.blockAt(crop).state().age()).isPositive();
  }

  @Test
  void fromLevelTwoSpareSeedsBecomeBoneMeal() {
    learn(2);
    GreenHands hands = handler(GreenHands.class);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.HARVESTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 4, 5);
    FakeItem seeds = FakeItem.of("wheat_seeds");
    seeds.setAmount(64);
    chest.setItem(0, seeds);
    FakeItem more = FakeItem.of("wheat_seeds");
    more.setAmount(8);
    chest.setItem(1, more);

    hands.pulse(bench.player);
    bench.advance(2);

    assertThat(chest.contains(Id.minecraft("bone_meal"), 1)).isTrue();
    assertThat(chest.contains(Id.minecraft("wheat_seeds"), 65)).isFalse();
  }

  @Test
  void atLevelOneSeedsAreKept() {
    learn(1);
    GreenHands hands = handler(GreenHands.class);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.HARVESTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 4, 5);
    FakeItem seeds = FakeItem.of("wheat_seeds");
    seeds.setAmount(64);
    chest.setItem(0, seeds);
    FakeItem more = FakeItem.of("wheat_seeds");
    more.setAmount(16);
    chest.setItem(1, more);

    hands.pulse(bench.player);
    bench.advance(2);

    assertThat(chest.contains(Id.minecraft("bone_meal"), 1)).isFalse();
  }
}
