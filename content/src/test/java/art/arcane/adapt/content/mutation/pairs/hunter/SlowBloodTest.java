package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SlowBloodTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private SlowBlood slow;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "chronos", SkillChronos.class);
    hunter.mutateOnly();
    hunter.relearn(AbilitySlot.THIRD, 3);
    slow = (SlowBlood) hunter.bench.kit.adaptation("hunter", "chronos", AbilitySlot.THIRD).getSignature();
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void onlyTheTrailedCreatureLosesItsHealing() {
    HunterMob trailed = hunter.zombie(0.5D, 3.5D);
    HunterMob other = hunter.zombie(1.5D, 3.5D);
    slow.bleed(hunter.bench.player, trailed, 3);
    assertThat(trailed.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(1);
    assertThat(regain(trailed).isCancelled()).isTrue();
    assertThat(regain(other).isCancelled()).isFalse();
    assertThat(other.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  @Test
  void aFirstRankTrailStartsAtSlownessOne() {
    HunterMob trailed = hunter.zombie(0.5D, 3.5D);
    slow.bleed(hunter.bench.player, trailed, 1);
    EffectInstance effect = trailed.effect(Id.minecraft("slowness"));
    assertThat(effect.amplifier()).isZero();
    assertThat(effect.durationTicks()).isPositive();
  }

  @Test
  void anAlreadyDeadTargetIsIgnored() {
    HunterMob dead = hunter.zombie(0.5D, 3.5D);
    dead.setHealth(0D);
    slow.bleed(hunter.bench.player, dead, 3);
    assertThat(dead.hasEffect(Id.minecraft("slowness"))).isFalse();
    assertThat(regain(dead).isCancelled()).isFalse();
  }

  private EntityRegainHealthEvent regain(HunterMob target) {
    EntityRegainHealthEvent event = new EntityRegainHealthEvent(target, 2D, EntityRegainHealthEvent.Reason.CUSTOM);
    slow.on(event);
    return event;
  }
}
