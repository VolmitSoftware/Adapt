package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Excavation, third ability: Ground Riposte throws the attacker back and slows it. */
class GroundRiposteTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private RiposteBench swords;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillExcavation.class, "excavation", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aRiposteThrowsTheAttackerBackAndSlowsIt() {
    swords.ability(1);
    assertThat(swords.handler(GroundRiposte.class)).isNotNull();
    swords.armByBlock();

    swords.hit(swords.zombie, 4D);

    assertThat(swords.zombie.velocity().z()).isGreaterThan(0D);
    assertThat(swords.zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void theTopLevelThrowsFarther() {
    swords.ability(1);
    swords.armByBlock();
    swords.hit(swords.zombie, 4D);
    double low = swords.zombie.velocity().z();

    swords.ability(3);
    swords.armByBlock();
    swords.hit(swords.zombie, 4D);

    assertThat(swords.zombie.velocity().z()).isGreaterThan(low);
  }

  @Test
  void aPlainHitThrowsNothing() {
    swords.ability(3);
    swords.riposteWindow();

    swords.hit(swords.zombie, 4D);

    assertThat(swords.zombie.hasEffect(SLOWNESS)).isFalse();
  }
}
