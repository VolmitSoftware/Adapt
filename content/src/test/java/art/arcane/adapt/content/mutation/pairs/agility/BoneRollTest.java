package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTragOul;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Trag Oul, third ability: Bone Roll softens a long fall with a bone. */
class BoneRollTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLongFallSneakingSpendsABoneToSoftenIt() {
    learn(1);
    bench.player.inventory().setItem(0, new FakeItem(Id.minecraft("bone"), 4));
    bench.player.setSneaking(true);

    EntityDamageEvent fall = AgilityParents.fall(bench, 20F);

    assertThat(fall.damage()).isCloseTo(17D * 0.9D, within(1.0E-9D));
    assertThat(bench.count(Id.minecraft("bone"))).isEqualTo(3);
  }

  @Test
  void withoutBonesTheFallIsWhole() {
    learn(3);
    bench.player.setSneaking(true);

    assertThat(AgilityParents.fall(bench, 20F).damage()).isEqualTo(17D);
  }

  private void learn(int level) {
    bench.ability("agility", "tragoul", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
