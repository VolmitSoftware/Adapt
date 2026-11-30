package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Chronos, third ability: Dragging Curse slows the swings of a cursed attacker. */
class DraggingCurseTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  @Test
  void atTheTopLevelAboutEveryThirdSwingOfACursedMobFallsShort() {
    hits.learn(AbilitySlot.THIRD, 3);
    FakeLiving attacker = hits.zombie(2.5D).withoutAttributes(Attributes.ATTACK_SPEED);
    hits.struck(attacker, 2D);

    int landed = 0;
    for (int swing = 0; swing < 10; swing++) {
      EntityDamageByEntityEvent hit = hits.struck(attacker, 2D);
      landed += hit.isCancelled() ? 0 : 1;
    }

    assertThat(landed).isEqualTo(7);
    assertThat(hits.cued()).isTrue();
  }

  @Test
  void anAttackerWithAnAttackSpeedSwingsSlowerInstead() {
    hits.learn(AbilitySlot.THIRD, 1);
    FakeLiving attacker = hits.zombie(2.5D);
    attacker.setAttributeBase(Attributes.ATTACK_SPEED, 4D);
    hits.struck(attacker, 2D);

    EntityDamageByEntityEvent hit = hits.struck(attacker, 2D);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(attacker.attributeValue(Attributes.ATTACK_SPEED)).isLessThan(4D);
  }

  @Test
  void withoutTheAbilityEverySwingLands() {
    hits.bench.kit.mutate("tragoul", "chronos");
    FakeLiving attacker = hits.zombie(2.5D);

    int landed = 0;
    for (int swing = 0; swing < 10; swing++) {
      landed += hits.struck(attacker, 2D).isCancelled() ? 0 : 1;
    }

    assertThat(landed).isEqualTo(10);
  }
}
