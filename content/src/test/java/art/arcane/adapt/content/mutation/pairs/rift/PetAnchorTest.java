package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Taming, third ability: Pet Anchor lands a Void Skin save beside your nearest pet. */
class PetAnchorTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveLandsBesideTheNearestPet() {
    bench.ability("rift", "taming", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "taming", AbilitySlot.THIRD, PetAnchor.class)).isNotNull();
    FakeLiving wolf = pet(10.5D, bench.player.uuid());

    PlayerTeleportEvent save = VoidSaveBench.save(bench);

    assertThat(save.to().distance(wolf.location())).isLessThanOrEqualTo(3D);
    assertThat(RiftTeleports.kind(save)).isEqualTo(RiftTeleports.Kind.BLINK);
  }

  @Test
  void aFarPetNeedsAHigherLevel() {
    bench.ability("rift", "taming", AbilitySlot.THIRD, 1);
    FakeLiving wolf = pet(-20.5D, bench.player.uuid());
    Loc landed = VoidSaveBench.save(bench).to();
    assertThat(landed.distance(wolf.location())).isGreaterThan(3D);
  }

  @Test
  void theTopLevelReachesAFarPet() {
    bench.ability("rift", "taming", AbilitySlot.THIRD, 3);
    FakeLiving wolf = pet(-20.5D, bench.player.uuid());

    assertThat(VoidSaveBench.save(bench).to().distance(wolf.location())).isLessThanOrEqualTo(3D);
  }

  @Test
  void aPetInAPlaceYouMayNotEnterIsNoAnchor() {
    bench.ability("rift", "taming", AbilitySlot.THIRD, 3);
    FakeLiving wolf = pet(10.5D, bench.player.uuid());

    PlayerTeleportEvent save = NoEntry.past(5D, () -> VoidSaveBench.save(bench));

    assertThat(save.to().distance(wolf.location())).isGreaterThan(3D);
  }

  @Test
  void someoneElsesPetIsNoAnchor() {
    bench.ability("rift", "taming", AbilitySlot.THIRD, 3);
    pet(10.5D, UUID.randomUUID());

    PlayerTeleportEvent save = VoidSaveBench.save(bench);

    assertThat(save.to()).isEqualTo(bench.player.location());
  }

  private FakeLiving pet(double x, UUID owner) {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(owner);
    for (int dx = -2; dx <= 2; dx++) {
      for (int dz = -2; dz <= 2; dz++) {
        bench.world.set((int) Math.floor(x) + dx, SignatureBench.Y - 1, dz, "stone");
      }
    }
    return bench.world.add(wolf);
  }
}
