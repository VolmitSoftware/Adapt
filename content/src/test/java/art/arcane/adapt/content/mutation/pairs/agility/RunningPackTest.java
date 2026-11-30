package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTaming;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Taming, second ability: Running Pack paces your pets on a long run. */
class RunningPackTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aTopSpeedRunPacesYourWolf() {
    learn(1);
    AgilityMob wolf = wolf();
    AgilityParents.topSpeed(bench);

    AgilityParents.move(bench);

    assertThat(wolf.hasEffect(SPEED)).isTrue();
  }

  @Test
  void aWalkLeavesThePackBehind() {
    learn(3);
    AgilityMob wolf = wolf();

    AgilityParents.move(bench);

    assertThat(wolf.hasEffect(SPEED)).isFalse();
  }

  private AgilityMob wolf() {
    AgilityMob wolf = AgilityMob.at(bench, "wolf", 4.5D, 0.5D);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    return wolf;
  }

  private void learn(int level) {
    bench.ability("agility", "taming", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
