package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Blocking, third ability: Return Brick spends guard stacks on a throw. */
class ReturnBrickTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "blocking", SkillBlocking.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aThrowSoonAfterABlockSpendsTheStacksForDamage() {
    rig.learn(AbilitySlot.THIRD, 3, ReturnBrick.class);
    rig.brickbat(5, "stone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    blocked(zombie);
    blocked(zombie);
    blocked(zombie);

    rig.throwAt(zombie);

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(6D);
  }

  @Test
  void aThrowWithoutABlockHitsAsUsual() {
    rig.learn(AbilitySlot.THIRD, 3, ReturnBrick.class);
    rig.brickbat(5, "stone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(zombie.damageTaken()).isPositive().isLessThan(2D);
  }

  private void blocked(FakeLiving attacker) {
    rig.bench.player.setBlocking(true);
    rig.bench.adapt.post(new EntityDamageByEntityEvent(rig.bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 1D, false, FinalDamage.IDENTITY));
    rig.bench.player.setBlocking(false);
  }
}
