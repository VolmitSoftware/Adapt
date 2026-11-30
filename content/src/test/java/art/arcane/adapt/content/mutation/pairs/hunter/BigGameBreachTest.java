package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Kinetics, second ability: Big Game Breach strips more armor from big game. */
class BigGameBreachTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "kinetics", SkillKinetics.class);
    hunter.bench.player.holding(FakeItem.of("mace"));
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aSmashOnARavagerStripsAnExtraLayer() {
    hunter.learn(AbilitySlot.SECOND, 1);
    learnParents();

    assertThat(layersAfterSmash("ravager")).isEqualTo(2);
  }

  @Test
  void aSmashOnAZombieStripsOnlyCometsLayer() {
    hunter.learn(AbilitySlot.SECOND, 3);
    learnParents();

    assertThat(layersAfterSmash("zombie")).isEqualTo(1);
  }

  @Test
  void withoutApexPredatorOnlyCometStrips() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("kinetics", Comet.class, 1);

    assertThat(layersAfterSmash("ravager")).isEqualTo(1);
  }

  private void learnParents() {
    hunter.bench.upgrade("kinetics", Comet.class, 1);
    hunter.bench.upgrade("hunter", ApexPredator.class, 1);
  }

  private int layersAfterSmash(String type) {
    HunterMob target = hunter.mob(type, 0.5D, 2.5D, EntityTrait.MONSTER);
    hunter.bench.adapt.post(new EntityAttemptSmashAttackEvent(hunter.bench.player, target, FakeItem.of("mace"), true,
        UseResult.DEFAULT));
    hunter.bench.advance(2);
    return target.modifiers(Attributes.ARMOR).size();
  }
}
