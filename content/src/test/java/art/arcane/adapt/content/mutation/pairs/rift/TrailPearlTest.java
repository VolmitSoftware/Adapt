package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Hunter, second ability: Trail Pearl lands a pearl at the head of your blood trail. */
class TrailPearlTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final int Y = SignatureBench.Y;

  @Test
  void aPearlLandsYouAtTheWoundedPrey() {
    bench.ability("rift", "hunter", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "hunter", AbilitySlot.SECOND, TrailPearl.class)).isNotNull();
    FakeLiving prey = wounded(12.5D);

    PlayerTeleportEvent pearl = pearl();

    assertThat(pearl.to().distance(prey.location())).isLessThan(1.5D);
  }

  @Test
  void farPreyNeedsAHigherLevel() {
    bench.ability("rift", "hunter", AbilitySlot.SECOND, 1);
    wounded(30.5D);

    assertThat(pearl().to().x()).isEqualTo(4.5D);
  }

  @Test
  void theTopLevelReachesFarPrey() {
    bench.ability("rift", "hunter", AbilitySlot.SECOND, 3);
    FakeLiving prey = wounded(30.5D);

    assertThat(pearl().to().distance(prey.location())).isLessThan(1.5D);
  }

  @Test
  void withoutATrailThePearlLandsWhereItFalls() {
    bench.ability("rift", "hunter", AbilitySlot.SECOND, 3);
    bench.upgrade("hunter", StalkersTrail.class, 1);

    assertThat(pearl().to().x()).isEqualTo(4.5D);
  }

  @Test
  void preyInsideAPlaceYouMayNotEnterLeavesThePearlWhereItFalls() {
    bench.ability("rift", "hunter", AbilitySlot.SECOND, 1);
    wounded(12.5D);

    assertThat(NoEntry.past(8D, this::pearl).to().x()).isEqualTo(4.5D);
  }

  @Test
  void preyBehindAWallLeavesThePearlWhereItFalls() {
    bench.ability("rift", "hunter", AbilitySlot.SECOND, 1);
    wounded(12.5D);
    for (int y = Y; y <= Y + 3; y++) {
      for (int z = -2; z <= 2; z++) {
        bench.world.set(8, y, z, "stone");
      }
    }

    assertThat(pearl().to().x()).isEqualTo(4.5D);
  }

  private FakeLiving wounded(double x) {
    bench.upgrade("hunter", StalkersTrail.class, 1);
    for (int dx = -2; dx <= 2; dx++) {
      bench.world.set((int) Math.floor(x) + dx, Y - 1, 0, "stone");
    }
    FakeLiving prey = MutationKit.zombie(bench.world, x, Y, 0.5D);
    bench.platform.host().track(prey);
    bench.kit.hit(bench.player, prey, 15D, false);
    return prey;
  }

  private PlayerTeleportEvent pearl() {
    Loc from = bench.player.location();
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, from, new Loc(bench.world, 4.5D, Y, 0.5D),
        TeleportCause.ENDER_PEARL));
  }
}
