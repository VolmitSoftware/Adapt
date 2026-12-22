package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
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

/** Rift leading Trag'oul, first ability: Servant Gate brings your Skeletal Servants along a blink or a pearl. */
class ServantGateTest {
  private static final DataKey<String> SERVANT = DataKey.adapt("tragoul_servant_owner", DataCodecs.STRING);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillTragOul.class));
    RiftArrivalMoves.floor(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlinkBringsTwoServantsAtTheFirstLevel() {
    bench.ability("rift", "tragoul", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "tragoul", AbilitySlot.FIRST, ServantGate.class)).isNotNull();
    FakeLiving near = servant(3.5D, bench.player.uuid());
    FakeLiving second = servant(5.5D, bench.player.uuid());
    FakeLiving third = servant(7.5D, bench.player.uuid());

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(near.location().distance(bench.player.location())).isLessThan(3D);
    assertThat(second.location().distance(bench.player.location())).isLessThan(3D);
    assertThat(third.location().x()).isEqualTo(7.5D);
  }

  @Test
  void theTopLevelBringsThreeServantsFromFarAway() {
    bench.ability("rift", "tragoul", AbilitySlot.FIRST, 3);
    List<FakeLiving> servants = List.of(servant(3.5D, bench.player.uuid()), servant(-5.5D, bench.player.uuid()),
        servant(20.5D, bench.player.uuid()));

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    for (FakeLiving servant : servants) {
      assertThat(servant.location().distance(bench.player.location())).isLessThan(3D);
    }
  }

  @Test
  void anotherPlayersServantAndAPlainSkeletonStay() {
    bench.ability("rift", "tragoul", AbilitySlot.FIRST, 3);
    FakeLiving stranger = servant(3.5D, UUID.randomUUID());
    FakeLiving skeleton = bench.world.add(new FakeLiving(Id.minecraft("skeleton"),
        new Loc(bench.world, 4.5D, SignatureBench.Y, 0.5D)));

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(stranger.location().x()).isEqualTo(3.5D);
    assertThat(skeleton.location().x()).isEqualTo(4.5D);
  }

  private FakeLiving servant(double x, UUID owner) {
    FakeLiving skeleton = new FakeLiving(Id.minecraft("skeleton"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    skeleton.data().set(SERVANT, owner.toString());
    return bench.world.add(skeleton);
  }
}
