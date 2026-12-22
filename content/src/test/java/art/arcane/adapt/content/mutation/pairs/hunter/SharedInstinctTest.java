package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.event.entity.DamageCause;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Golemancy, first ability: Shared Instinct passes hit buffs to nearby golems. */
class SharedInstinctTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private HunterGolems golems;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "golemancy", SkillGolemancy.class);
    golems = new HunterGolems(hunter);
  }

  @AfterEach
  void stop() {
    golems.close();
    hunter.close();
  }

  @Test
  void aFrenziedHitGivesANearbyGolemStrengthForSeventyPercentOfTheTime() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    HunterMob golem = golems.golem(4.5D, 0.5D, GolemCoreType.GUARDIAN);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(1);

    assertThat(golem.effect(HunterKit.STRENGTH).durationTicks()).isEqualTo(70);
  }

  @Test
  void theTopLevelReachesAGolemSixteenBlocksAway() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    HunterMob golem = golems.golem(14.5D, 0.5D, GolemCoreType.GUARDIAN);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(1);

    assertThat(golem.effect(HunterKit.STRENGTH).durationTicks()).isEqualTo(100);
  }

  @Test
  void aGolemPastTheFirstLevelRadiusGetsNothing() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    HunterMob golem = golems.golem(14.5D, 0.5D, GolemCoreType.GUARDIAN);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(1);

    assertThat(golem.hasEffect(HunterKit.STRENGTH)).isFalse();
  }
}
