package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Seaborne leading Hunter, second ability: Ink Escape keeps blinded monsters off you. */
class InkEscapeTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillHunter.class, "hunter");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aBlindedMonsterCannotTargetYou() {
    sea.ability(AbilitySlot.SECOND, 1, InkEscape.class);
    FakeLiving zombie = sea.monster(2D);

    hurt();
    EntityTargetEvent target = sea.bench.adapt.post(new EntityTargetEvent(zombie, sea.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));

    assertThat(target.isCancelled()).isTrue();
  }

  @Test
  void withoutTheAbilityTheMonsterMayTarget() {
    sea.mutateOnly();
    FakeLiving zombie = sea.monster(2D);

    hurt();
    EntityTargetEvent target = sea.bench.adapt.post(new EntityTargetEvent(zombie, sea.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));

    assertThat(target.isCancelled()).isFalse();
  }

  private void hurt() {
    sea.inWater(true);
    sea.bench.adapt.post(new EntityDamageEvent(sea.bench.player, DamageCause.DROWNING, Id.minecraft("drown"), 1D,
        FinalDamage.IDENTITY));
    sea.bench.advance(3);
  }
}
