package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.TeleportCause;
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

/** Rift leading Taming, first ability: Pack Step brings your nearest pets along a pearl or a blink. */
class PackStepTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillTaming.class));
    RiftArrivalMoves.floor(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPearlBringsTheNearestPetToYourSide() {
    bench.ability("rift", "taming", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "taming", AbilitySlot.FIRST, PackStep.class)).isNotNull();
    FakeLiving near = pet(3.5D, bench.player.uuid());
    FakeLiving farther = pet(6.5D, bench.player.uuid());

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(near.location().distance(bench.player.location())).isLessThan(3D);
    assertThat(farther.location().x()).isEqualTo(6.5D);
  }

  @Test
  void theTopLevelBringsTwoPetsFromFartherAway() {
    bench.ability("rift", "taming", AbilitySlot.FIRST, 3);
    FakeLiving first = pet(3.5D, bench.player.uuid());
    FakeLiving second = pet(-10.5D, bench.player.uuid());

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(first.location().distance(bench.player.location())).isLessThan(3D);
    assertThat(second.location().distance(bench.player.location())).isLessThan(3D);
    assertThat(first.location().blockPos()).isNotEqualTo(second.location().blockPos());
  }

  @Test
  void aCommandTeleportBringsNoPetAndAStrangersPetNeverComes() {
    bench.ability("rift", "taming", AbilitySlot.FIRST, 3);
    FakeLiving stranger = pet(3.5D, UUID.randomUUID());
    FakeLiving mine = pet(4.5D, bench.player.uuid());

    RiftArrivalMoves.move(bench, RiftArrivalMoves.far(bench), TeleportCause.COMMAND);
    assertThat(mine.location().x()).isEqualTo(4.5D);

    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));
    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(stranger.location().x()).isEqualTo(3.5D);
    assertThat(mine.location().distance(bench.player.location())).isLessThan(3D);
  }

  @Test
  void aPlainRiftBlinkBringsAPetToo() {
    bench.ability("rift", "taming", AbilitySlot.FIRST, 1);
    FakeLiving mine = pet(3.5D, bench.player.uuid());

    RiftArrivalMoves.riftBlink(bench, RiftArrivalMoves.far(bench));

    assertThat(mine.location().distance(bench.player.location())).isLessThan(3D);
  }

  @Test
  void withoutTheAbilityPetsStay() {
    bench.kit.mutate("rift", "taming");
    FakeLiving mine = pet(3.5D, bench.player.uuid());

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(mine.location().x()).isEqualTo(3.5D);
  }

  private FakeLiving pet(double x, UUID owner) {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(owner);
    return bench.world.add(wolf);
  }
}
