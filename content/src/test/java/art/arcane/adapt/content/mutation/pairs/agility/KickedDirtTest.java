package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillExcavation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Excavation, third ability: Kicked Dirt blinds the attacker with a clod. */
class KickedDirtTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRecoveryJumpOffDirtBlindsTheAttacker() {
    learn(1);
    bench.world.set(0, SignatureBench.Y - 1, 0, "dirt");
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityParents.struck(bench, zombie);

    AgilityParents.jump(bench);

    assertThat(zombie.effect(BLINDNESS).durationTicks()).isEqualTo(20);
  }

  @Test
  void aRecoveryJumpOffStoneKicksNothing() {
    learn(3);
    bench.world.set(0, SignatureBench.Y - 1, 0, "stone");
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityParents.struck(bench, zombie);

    AgilityParents.jump(bench);

    assertThat(zombie.hasEffect(BLINDNESS)).isFalse();
  }

  private void learn(int level) {
    bench.ability("agility", "excavation", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
