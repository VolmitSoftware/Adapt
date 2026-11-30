package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Blocking leading Architect, third ability: Rampart Counter builds more stacks beside a placed wall. */
class RampartCounterTest {
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "architect", SkillArchitect.class);
  }

  private MockedStatic<XpProvenance> provenance;

  @AfterEach
  void stop() {
    if (provenance != null) {
      provenance.close();
    }
    shield.close();
  }

  @Test
  void aBlockedShotBesideAWallGivesTwoStacks() {
    shield.ability(AbilitySlot.THIRD, 1, RampartCounter.class);
    wall();
    shield.shield();
    shield.bench.player.setBlocking(true);

    shotBy(shield.zombie(0.5D, 10.5D));

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(2);
  }

  @Test
  void theTopLevelHoldsThreeExtraStacks() {
    shield.ability(AbilitySlot.THIRD, 3, RampartCounter.class);
    wall();
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    for (int hit = 0; hit < 12; hit++) {
      shield.blocked(attacker, 3D);
    }

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(8);
  }

  @Test
  void awayFromAWallStacksStopAtFive() {
    shield.ability(AbilitySlot.THIRD, 3, RampartCounter.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    for (int hit = 0; hit < 12; hit++) {
      shield.blocked(attacker, 3D);
    }

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(5);
  }

  private void wall() {
    for (int x = -1; x <= 1; x++) {
      BlockPos at = new BlockPos(x, SignatureBench.Y, 2);
      shield.bench.world.set(at, FakeBlockState.of("cobblestone"));
    }
    provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS);
    provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class)))
        .thenAnswer((InvocationOnMock call) -> COBBLESTONE.equals(call.<BlockRef>getArgument(0).type()));
  }

  private EntityDamageByEntityEvent shotBy(FakeLiving shooter) {
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(0, 0, -1));
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
  }
}
