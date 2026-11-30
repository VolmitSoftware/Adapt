package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.DamageCause;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Rift, second ability: Hunted Blink rearms Phase Step's blink when Blood Frenzy fires. */
class HuntedBlinkTest {
  private static final long BLINK_COOLDOWN = 60_000L;

  @TempDir
  Path data;

  private HunterBench hunter;
  private Cooldowns blinks;

  @BeforeEach
  void start() throws ReflectiveOperationException {
    hunter = new HunterBench(data, "rift", SkillRift.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    PhaseStep phase = (PhaseStep) hunter.bench.registry.getAdaptation(PhaseStep.ID);
    Field field = PhaseStep.class.getDeclaredField("blinkCooldowns");
    field.setAccessible(true);
    blinks = (Cooldowns) field.get(phase);
    blinks.mark(hunter.bench.player.uuid(), BLINK_COOLDOWN);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aFrenziedHitRearmsTheBlink() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    hunter.bench.upgrade("rift", PhaseStep.class, 1);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(blinks.isReady(hunter.bench.player.uuid(), BLINK_COOLDOWN)).isTrue();
  }

  @Test
  void theTopLevelRearmsToo() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("rift", PhaseStep.class, 1);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(blinks.isReady(hunter.bench.player.uuid(), BLINK_COOLDOWN)).isTrue();
  }

  @Test
  void withoutTheAbilityTheBlinkStaysSpent() {
    hunter.bench.upgrade("rift", PhaseStep.class, 1);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(blinks.isReady(hunter.bench.player.uuid(), BLINK_COOLDOWN)).isFalse();
  }
}
