package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class HeatTemperedTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillBlocking.class, "blocking");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void blockingABlazeShotMendsTheShieldAndFeedsYou() {
    nether.learn(AbilitySlot.THIRD, 1, HeatTempered.class);
    raise();
    nether.bench.player.setFoodLevel(10);

    shot();

    assertThat(wear()).isEqualTo(16);
    assertThat(nether.bench.player.foodLevel()).isGreaterThan(10);
  }

  @Test
  void theTopLevelMendsMore() {
    nether.learn(AbilitySlot.THIRD, 3, HeatTempered.class);
    raise();

    shot();

    assertThat(wear()).isEqualTo(12);
  }

  @Test
  void anUnblockedShotMendsNothing() {
    nether.learn(AbilitySlot.THIRD, 3, HeatTempered.class);
    raise();
    nether.bench.player.setBlocking(false);

    shot();

    assertThat(wear()).isEqualTo(20);
  }

  private int wear() {
    return nether.bench.player.inventory().offHand().damage();
  }

  private void raise() {
    FakeItem shield = FakeItem.tool("shield", 336);
    shield.setDamage(20);
    nether.bench.player.inventory().setOffHand(shield);
    nether.bench.player.setBlocking(true);
  }

  private void shot() {
    FakeProjectile charge = nether.bench.world.add(new FakeProjectile(Id.minecraft("small_fireball"),
        new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 2D)));
    charge.trait(EntityTrait.FIREBALL);
    nether.bench.adapt.post(new EntityDamageByEntityEvent(nether.bench.player, charge, charge, DamageCause.PROJECTILE,
        Id.minecraft("fireball"), 5D, false, FinalDamage.IDENTITY));
  }
}
