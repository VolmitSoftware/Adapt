package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class StriderChargeTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillKinetics.class, "kinetics");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aSprintingSpearChargeWorksOnNetherLand() {
    nether.learn(AbilitySlot.THIRD, 3, StriderCharge.class);
    nether.bench.world.environment(Environment.NETHER, 0L);
    nether.bench.player.setSprinting(true);
    FakeLiving target = nether.zombie(1.5D, 1.5D);
    assertThat(stab(nether.bench.player, target).damage()).isEqualTo(7D);
    assertThat(target.fireTicks()).isPositive();
  }

  @Test
  void aSpearHitFromAStriderAddsFire() {
    nether.learn(AbilitySlot.THIRD, 1, StriderCharge.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);

    assertThat(stab(nether.riding(nether.mob("strider", 0.5D, 0.5D)), zombie).damage()).isEqualTo(5D);
    assertThat(zombie.fireTicks()).isPositive();
  }

  @Test
  void theTopLevelAddsThree() {
    nether.learn(AbilitySlot.THIRD, 3, StriderCharge.class);

    assertThat(stab(nether.riding(nether.mob("strider", 0.5D, 0.5D)), nether.zombie(1.5D, 1.5D)).damage()).isEqualTo(7D);
  }

  @Test
  void theGroundTheStriderCoversAddsItsSpeed() {
    nether.learn(AbilitySlot.THIRD, 3, StriderCharge.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);
    FakePlayer rider = nether.riding(strider);
    for (int tick = 0; tick < 4; tick++) {
      Loc from = strider.location();
      strider.moveTo(from.add(0.3D, 0D, 0D));
      nether.bench.adapt.post(new PlayerMoveEvent(rider, from, strider.location()));
      nether.bench.advance(1);
    }

    assertThat(stab(rider, nether.zombie(1.5D, 1.5D)).damage()).isGreaterThan(8D);
  }

  @Test
  void onSolidGroundASpearHitIsPlain() {
    nether.learn(AbilitySlot.THIRD, 3, StriderCharge.class);

    assertThat(stab(nether.bench.player, nether.zombie(1.5D, 1.5D)).damage()).isEqualTo(4D);
  }

  @Test
  void aSpearHitWhileStridingOverLavaAddsFire() {
    nether.learn(AbilitySlot.THIRD, 2, StriderCharge.class);
    nether.lavaUnderfoot();
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);

    assertThat(stab(nether.bench.player, zombie).damage()).isEqualTo(6D);
    assertThat(zombie.fireTicks()).isPositive();
  }

  @Test
  void strideHitIgnoresVelocity() {
    nether.learn(AbilitySlot.THIRD, 3, StriderCharge.class);
    nether.lavaUnderfoot();
    nether.bench.player.setVelocity(new Vec3(2D, 0D, 0D));

    assertThat(stab(nether.bench.player, nether.zombie(1.5D, 1.5D)).damage()).isEqualTo(7D);
  }

  private EntityDamageByEntityEvent stab(FakePlayer attacker, FakeLiving target) {
    attacker.holding(FakeItem.tool("iron_spear", 250));
    return nether.bench.adapt.post(new EntityDamageByEntityEvent(target, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
