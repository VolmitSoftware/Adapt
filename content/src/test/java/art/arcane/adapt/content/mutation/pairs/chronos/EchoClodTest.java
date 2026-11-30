package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Excavation, first ability: Echo Clod replays clods. */
class EchoClodTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theThrowEchoesASecondLater() {
    bench.ability("chronos", "excavation", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    land(zombie, true);
    bench.advance(10);
    assertThat(zombie.damageTaken()).isZero();
    bench.advance(15);

    assertThat(zombie.damageTaken()).isCloseTo(8D * 0.5D, within(1.0E-6D));
  }

  @Test
  void theOtherKindOfThrowDoesNotEcho() {
    bench.ability("chronos", "excavation", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    land(zombie, false);
    bench.advance(25);

    assertThat(zombie.damageTaken()).isZero();
  }

  private void land(FakeLiving target, boolean clod) {
    FakeProjectile ball = bench.world.add(new FakeProjectile(Id.minecraft("snowball"),
        new Loc(bench.world, 4D, SignatureBench.Y + 1D, 0.5D)));
    ball.setShooter(bench.player);
    if (clod) {
      ball.data().set(AxeThrow.FLUNG_KEY, (byte) 1);
    }
    bench.adapt.post(new ProjectileHitEvent(ball, target, null, null));
    bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 8D, false, FinalDamage.IDENTITY));
  }
}
