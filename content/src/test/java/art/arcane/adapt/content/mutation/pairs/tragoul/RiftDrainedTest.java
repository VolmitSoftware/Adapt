package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftEnderTaglock;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Rift, third ability: Rift Drained drains your taglocked creature from afar. */
class RiftDrainedTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private OverflowHealMob tagged;
  private double drain;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillRift.class));
    drain = OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3).getDrainDamage(3);
    tagged = OverflowHealBench.hunter(bench, 20.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aTaggedCreatureTwentyBlocksOffIsDrainedAtTheSecondLevel() {
    bench.ability("tragoul", "rift", AbilitySlot.THIRD, 2);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    assertThat(bench.handler("tragoul", "rift", AbilitySlot.THIRD, RiftDrained.class)).isNotNull();
    carryTaglock();

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 2D);
    bench.advance(3);

    assertThat(tagged.health()).isCloseTo(20D - drain, within(1.0E-9D));
  }

  @Test
  void theFirstLevelDoesNotReachThatFar() {
    bench.ability("tragoul", "rift", AbilitySlot.THIRD, 1);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    carryTaglock();

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 2D);
    bench.advance(3);

    assertThat(tagged.health()).isEqualTo(20D);
  }

  @Test
  void withoutATaglockPearlNothingFarIsDrained() {
    bench.ability("tragoul", "rift", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 2D);
    bench.advance(3);

    assertThat(tagged.health()).isEqualTo(20D);
  }

  private void carryTaglock() {
    ItemRef pearl = AdaptApi.platform().host().items().create(Id.minecraft("ender_pearl"));
    pearl.data().set(DataKey.adapt(RiftEnderTaglock.TARGET_KEY_NAME, DataCodecs.STRING), tagged.uuid().toString());
    bench.player.inventory().addItem(pearl);
  }
}
