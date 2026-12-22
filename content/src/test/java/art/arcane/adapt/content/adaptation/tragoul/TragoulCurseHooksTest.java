package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Curse of Frailty laid by a pair: the plain curse, and the curse as damage modifiers that refresh and never stack. */
class TragoulCurseHooksTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class));
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPairCurseLaysTheLevelOneCurseWithoutTheAdaptation() {
    FakeLiving zombie = zombie(2.5D);

    TragoulCurseOfFrailty.curse(zombie, bench.player, 80);
    bench.advance(3);

    assertThat(TragoulCurseOfFrailty.cursed(zombie)).isTrue();
  }

  @Test
  void theModifierCurseCutsWhatTheTargetDealsAndRaisesWhatItTakes() {
    FakeLiving zombie = zombie(2.5D);

    TragoulCurseOfFrailty.curse(zombie, bench.player, 80, 0.2D, 0.1D);
    bench.advance(3);

    assertThat(TragoulCurseOfFrailty.cursed(zombie)).isTrue();
    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isFalse();
    assertThat(hit(zombie, bench.player)).isCloseTo(8D, within(1.0E-9D));
    assertThat(hit(bench.player, zombie)).isCloseTo(11D, within(1.0E-9D));
  }

  @Test
  void aRefreshKeepsTheStrongerValuesAndNeverStacks() {
    FakeLiving zombie = zombie(2.5D);

    TragoulCurseOfFrailty.curse(zombie, bench.player, 80, 0.2D, 0.1D);
    TragoulCurseOfFrailty.curse(zombie, bench.player, 80, 0.1D, 0.05D);
    TragoulCurseOfFrailty.curse(zombie, bench.player, 80, 0.2D, 0.1D);
    bench.advance(3);

    assertThat(hit(zombie, bench.player)).isCloseTo(8D, within(1.0E-9D));
    assertThat(hit(bench.player, zombie)).isCloseTo(11D, within(1.0E-9D));
  }

  @Test
  void theSourceCannotCurseItself() {
    TragoulCurseOfFrailty.curse(bench.player, bench.player, 80, 0.2D, 0.1D);
    bench.advance(3);

    assertThat(TragoulCurseOfFrailty.cursed(bench.player)).isFalse();
    assertThat(hit(bench.player, zombie(2.5D))).isEqualTo(10D);
  }

  private double hit(LivingRef attacker, LivingRef victim) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY)).damage();
  }

  private FakeLiving zombie(double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
    zombie.setHealth(20D);
    return zombie;
  }
}
