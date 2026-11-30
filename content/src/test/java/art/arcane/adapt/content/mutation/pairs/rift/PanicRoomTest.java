package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Architect, third ability: Panic Room boxes you in tinted glass after a Void Skin save. */
class PanicRoomTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");

  @Test
  void aSaveWallsYouInUntilTheBoxOpens() {
    bench.ability("rift", "architect", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "architect", AbilitySlot.THIRD, PanicRoom.class)).isNotNull();

    PlayerTeleportEvent save = VoidSaveBench.save(bench);
    BlockRef feet = bench.world.blockAt(save.to());

    assertThat(feet.relative(1, 0, 0).type()).isEqualTo(TINTED_GLASS);
    assertThat(feet.relative(-1, 1, 1).type()).isEqualTo(TINTED_GLASS);
    assertThat(feet.relative(0, 2, 0).type()).isEqualTo(TINTED_GLASS);
    assertThat(feet.isAir()).isTrue();
    assertThat(feet.relative(0, 1, 0).isAir()).isTrue();

    bench.advance(61);

    assertThat(feet.relative(1, 0, 0).isAir()).isTrue();
    assertThat(feet.relative(0, 2, 0).isAir()).isTrue();
  }

  @Test
  void theTopLevelHoldsTheBoxLonger() {
    bench.ability("rift", "architect", AbilitySlot.THIRD, 3);

    BlockRef feet = bench.world.blockAt(VoidSaveBench.save(bench).to());
    bench.advance(61);

    assertThat(feet.relative(1, 0, 0).type()).isEqualTo(TINTED_GLASS);
    bench.advance(40);
    assertThat(feet.relative(1, 0, 0).isAir()).isTrue();
  }

  @Test
  void aPlainBlinkBuildsNoBox() {
    bench.ability("rift", "architect", AbilitySlot.THIRD, 3);
    VoidSaveBench.ready(bench);

    PlayerTeleportEvent blink = VoidSaveBench.blink(bench, bench.player.location(),
        bench.player.location().add(5D, 0D, 0D));

    assertThat(bench.world.blockAt(blink.to()).relative(1, 0, 0).isAir()).isTrue();
  }
}
