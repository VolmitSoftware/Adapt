package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Nether, first ability: Fire Blooded lets lava and magma set off Blood Frenzy. */
class FireBloodedTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void itIsEnoughForThePreyToBeBurning() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    zombie.setFireTicks(60);
    hunter.hit(zombie, 3D);
    assertThat(hunter.bench.player.hasEffect(HunterKit.REGENERATION)).isTrue();
    assertThat(hunter.bench.player.fireTicks()).isNotPositive();
  }

  @Test
  void lavaSetsOffBloodFrenzysRegeneration() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);

    hunter.struck(DamageCause.LAVA, "lava", 4D);

    assertThat(hunter.bench.player.hasEffect(HunterKit.REGENERATION)).isTrue();
  }

  @Test
  void lavaHellwalkerKeepsOffStillSetsOffBloodFrenzy() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    hunter.bench.upgrade("nether", Hellwalker.class, 1);

    EntityDamageEvent lava = hunter.struck(DamageCause.LAVA, "lava", 4D);

    assertThat(lava.isCancelled()).isTrue();
    assertThat(hunter.bench.player.hasEffect(HunterKit.REGENERATION)).isTrue();
  }

  @Test
  void aSecondBurnInsideTheIntervalCountsForNothing() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    hunter.struck(DamageCause.HOT_FLOOR, "hot_floor", 1D);
    hunter.bench.player.removeEffect(HunterKit.REGENERATION);
    hunter.bench.player.removeEffect(Id.minecraft("hunger"));

    hunter.struck(DamageCause.HOT_FLOOR, "hot_floor", 1D);

    assertThat(hunter.bench.player.hasEffect(HunterKit.REGENERATION)).isFalse();
  }

  @Test
  void withoutTheAbilityLavaSetsOffNothing() {
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);

    hunter.struck(DamageCause.LAVA, "lava", 4D);

    assertThat(hunter.bench.player.hasEffect(HunterKit.REGENERATION)).isFalse();
  }
}
