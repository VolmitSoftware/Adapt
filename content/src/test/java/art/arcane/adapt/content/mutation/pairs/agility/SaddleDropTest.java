package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Vec3;
import java.util.UUID;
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

/** Agility leading Taming, first ability: Saddle Drop lands you in the saddle of your mount. */
class SaddleDropTest {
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
  void fallingOntoYourHorseSeatsYou() {
    learn(1);
    AgilityMob horse = horse(bench.player.uuid());

    drop();

    assertThat(horse.passengers()).contains(bench.player);
    assertThat(horse.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(60);
  }

  @Test
  void someoneElsesHorseIsLeftAlone() {
    learn(3);
    AgilityMob horse = horse(UUID.randomUUID());

    drop();

    assertThat(horse.passengers()).isEmpty();
  }

  private AgilityMob horse(UUID owner) {
    AgilityMob horse = AgilityMob.at(bench, "horse", 0.5D, 0.5D);
    horse.trait(EntityTrait.VEHICLE);
    horse.trait(EntityTrait.TAMEABLE);
    horse.setTameOwner(owner);
    horse.moveTo(horse.location().add(0D, -2.6D, 0D));
    return horse;
  }

  private void drop() {
    bench.player.setOnGround(false);
    bench.player.setFallDistance(5F);
    bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));
    AgilityParents.move(bench);
  }

  private void learn(int level) {
    bench.ability("agility", "taming", AbilitySlot.FIRST, level);
  }
}
