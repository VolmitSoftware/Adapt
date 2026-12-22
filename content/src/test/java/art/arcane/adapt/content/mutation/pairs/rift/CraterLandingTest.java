package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;

/** Rift leading Excavation, first ability: Crater Landing blows out soft ground and hurls clods at mobs. */
class CraterLandingTest {
  private static final int GROUND_Y = SignatureBench.Y - 1;
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillExcavation.class));
    for (int x = 38; x <= 42; x++) {
      for (int z = -2; z <= 2; z++) {
        bench.world.set(x, GROUND_Y, z, "dirt");
      }
    }
    zombie = RiftArrivalMoves.zombie(bench, RiftArrivalMoves.FAR_X + 4D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aClodKeepsItsSoilButRespectsAClaimThatStartsDuringFlight() {
    bench.ability("rift", "excavation", AbilitySlot.FIRST, 3);
    AtomicReference<ThrownSpec> spec = new AtomicReference<>();
    AtomicReference<Id> soil = new AtomicReference<>();
    Thrown clod = mock(Thrown.class);
    AdaptPorts.install(ThrownPort.class, new ThrownPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Thrown> throwBlock(EntityRef thrower, BlockStateRef state, Loc from, Vec3 velocity, ThrownSpec thrown) {
        spec.set(thrown);
        soil.set(state.type());
        return Optional.of(clod);
      }
    });
    try {
      RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));
      assertThat(bench.world.blockAt(40, GROUND_Y, 0).type().isAir()).isTrue();
      assertThat(soil.get()).isEqualTo(DIRT);
      try (ClaimPast ignored = ClaimPast.open(41D, ProtectionCheck.PVE)) {
        spec.get().onHit().accept(new ThrownHit(clod, zombie, null, zombie.location(), new Vec3(0D, 0D, 1D)));
        bench.advance(4);
      }
      assertThat(zombie.damageTaken()).isZero();
    } finally {
      AdaptPorts.uninstall(ThrownPort.class);
    }
  }

  @Test
  void theWholeCraterCannotOneShotAPlayer() {
    bench.ability("rift", "excavation", AbilitySlot.FIRST, 3);
    zombie.remove();
    FakePlayer foe = bench.platform.player("Foe", RiftArrivalMoves.FAR_X + 3D, SignatureBench.Y, 0.5D);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(foe.damageTaken()).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void aPearlOnDirtBlowsOutTheBlockUnderYouAndHurlsFourClods() {
    bench.ability("rift", "excavation", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "excavation", AbilitySlot.FIRST, CraterLanding.class)).isNotNull();

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.world.blockAt(40, GROUND_Y, 0).type().isAir()).isTrue();
    assertThat(bench.world.blockAt(41, GROUND_Y, 0).type()).isEqualTo(DIRT);
    assertThat(zombie.damageTaken()).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void theTopLevelBlowsOutAThreeWideHollowAndThrowsNineClods() {
    bench.ability("rift", "excavation", AbilitySlot.FIRST, 3);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    for (int x = 39; x <= 41; x++) {
      for (int z = -1; z <= 1; z++) {
        assertThat(bench.world.blockAt(x, GROUND_Y, z).type().isAir()).isTrue();
      }
    }
    assertThat(bench.world.blockAt(42, GROUND_Y, 0).type()).isEqualTo(DIRT);
    assertThat(zombie.damageTaken()).isCloseTo(27D, within(1.0E-9D));
  }

  @Test
  void stoneOrABlinkLeavesTheGroundWhole() {
    bench.ability("rift", "excavation", AbilitySlot.FIRST, 3);
    bench.world.set(40, GROUND_Y, 0, "stone");
    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));
    assertThat(bench.world.blockAt(41, GROUND_Y, 0).type()).as("stone").isEqualTo(DIRT);

    bench.world.set(40, GROUND_Y, 0, "dirt");
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    assertThat(bench.world.blockAt(40, GROUND_Y, 0).type()).as("blink").isEqualTo(DIRT);
    assertThat(zombie.damageTaken()).isZero();
  }
}
