package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The cells a Tidecaller surge reports to pair listeners. */
class SeaborneTidecallerCellsTest {
  private static final Id KEY = Id.adapt("test/tidecaller_cells");

  @TempDir
  Path data;

  @Test
  void aSurgeReportsEachCellOnceFromStartToEndAndNoMoreThanTheCap() {
    TestPlatform platform = TestPlatform.builder(data).build();
    Loc from = new Loc(platform.world(), 0.5D, 60D, 0.5D);

    List<BlockRef> straight = SeaborneTidecaller.cells(from, from.add(5D, 0D, 0D));
    List<BlockRef> far = SeaborneTidecaller.cells(from, from.add(200D, 0D, 0D));

    assertThat(straight).hasSize(6);
    assertThat(straight.getFirst().x()).isZero();
    assertThat(straight.getLast().x()).isEqualTo(5);
    assertThat(far).hasSize(64);
  }

  @Test
  void aSurgeListenerHearsTheSurgeOfAnyOtherAbility() {
    int[] heard = new int[1];
    Subscription sub = SeaborneSurge.onSurge((PlayerRef p) -> heard[0]++);

    SeaborneSurge.surged(null);
    sub.cancel();
    SeaborneSurge.surged(null);

    assertThat(heard[0]).isEqualTo(1);
  }

  @Test
  void aKeyedListenerHearsTheCellsCrossedAndTheSameKeyReplacesIt() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Caller", 0.5D, 60D, 0.5D);
    Loc from = player.location();
    List<Integer> first = new ArrayList<>();
    List<Integer> second = new ArrayList<>();

    SeaborneTidecaller.onSurge(KEY, (PlayerRef p, List<BlockRef> cells) -> first.add(cells.size()));
    SeaborneTidecaller.crossed(player, from, from.add(3D, 0D, 0D));
    SeaborneTidecaller.onSurge(KEY, (PlayerRef p, List<BlockRef> cells) -> second.add(cells.size()));
    SeaborneTidecaller.crossed(player, from, from.add(3D, 0D, 0D));
    SeaborneTidecaller.onSurge(KEY, (PlayerRef p, List<BlockRef> cells) -> { });

    assertThat(first).containsExactly(4);
    assertThat(second).containsExactly(4);
  }
}
