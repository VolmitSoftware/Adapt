package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.entity.DamageCause;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Taming, second ability: Pack Adrenaline shares Blood Frenzy with nearby pets. */
class PackAdrenalineTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "taming", SkillTaming.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aNearbyPetGetsSpeedAndStrength() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    HunterMob wolf = hunter.pet(4.5D, 0.5D);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(1);

    assertThat(wolf.effect(HunterKit.STRENGTH).durationTicks()).isEqualTo(50);
    assertThat(wolf.hasEffect(HunterKit.SPEED)).isTrue();
  }

  @Test
  void theTopLevelReachesPetsSixteenBlocksAway() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    HunterMob wolf = hunter.pet(14.5D, 0.5D);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(1);

    assertThat(wolf.hasEffect(HunterKit.STRENGTH)).isTrue();
  }

  @Test
  void aWildWolfGetsNothing() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    HunterMob wolf = hunter.mob("wolf", 4.5D, 0.5D);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(1);

    assertThat(wolf.hasEffect(HunterKit.STRENGTH)).isFalse();
  }
}
