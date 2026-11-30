package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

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
  void onFootASpearHitIsPlain() {
    nether.learn(AbilitySlot.THIRD, 3, StriderCharge.class);

    assertThat(stab(nether.bench.player, nether.zombie(1.5D, 1.5D)).damage()).isEqualTo(4D);
  }

  private EntityDamageByEntityEvent stab(FakePlayer attacker, FakeLiving target) {
    attacker.holding(FakeItem.tool("iron_spear", 250));
    return nether.bench.adapt.post(new EntityDamageByEntityEvent(target, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
