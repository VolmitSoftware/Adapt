package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Taming, second ability: Shared Supper heals your pets when you eat. */
class SharedSupperTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillTaming.class));
    bench.player.setFoodLevel(10);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMealHealsANearbyPetForAQuarterOfTheFood() {
    learn(1);
    HerbalismG3Mob wolf = HerbalismG3Mob.pet(bench.platform, bench.player, 3.5D, 0.5D);
    wolf.setHealth(10D);

    HerbalismG3Tests.eat(bench, "bread", 4);
    bench.advance(1);

    assertThat(wolf.health()).isEqualTo(11D);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelHealsHalfAndReachesFurther() {
    learn(3);
    HerbalismG3Mob wolf = HerbalismG3Mob.pet(bench.platform, bench.player, 14.5D, 0.5D);
    wolf.setHealth(10D);

    HerbalismG3Tests.eat(bench, "bread", 4);
    bench.advance(1);

    assertThat(wolf.health()).isEqualTo(12D);
  }

  @Test
  void wildAnimalsAreNotHealed() {
    learn(3);
    HerbalismG3Mob cow = HerbalismG3Mob.animal(bench.platform, Id.minecraft("cow"), 3.5D, 0.5D);
    cow.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    cow.setHealth(10D);

    HerbalismG3Tests.eat(bench, "bread", 4);
    bench.advance(1);

    assertThat(cow.health()).isEqualTo(10D);
  }

  private void learn(int level) {
    bench.ability("herbalism", "taming", AbilitySlot.SECOND, level);
    assertThat(bench.handler("herbalism", "taming", AbilitySlot.SECOND, SharedSupper.class)).isNotNull();
  }
}
