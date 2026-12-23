package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;

import java.nio.file.Path;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A shot that reached a player and lives on is sent anew to the others who see it. */
class ResentShotTest {
  @TempDir
  Path data;

  private final ViewerHost viewers = mock(ViewerHost.class);
  private SignatureBench bench;
  private FakePlayer watcher;

  @BeforeEach
  void start() {
    bench = new SignatureBench(TestPlatform.builder(data).viewers(viewers).build(), List.of(SkillRanged.class));
    watcher = bench.platform.player("Watcher", 6D, SignatureBench.Y, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theWatcherGetsTheArrowAgainAndTheStruckPlayerKeepsIt() {
    FakeProjectile arrow = shot("arrow");
    when(viewers.canSee(watcher, arrow)).thenReturn(true);

    RangedProjectiles.resend(arrow, bench.player);
    bench.advance(1);

    InOrder order = inOrder(viewers);
    order.verify(viewers).hideEntity(watcher, arrow);
    order.verify(viewers).showEntity(watcher, arrow);
    verify(viewers, never()).hideEntity(bench.player, arrow);
  }

  @Test
  void aShotHiddenFromAWatcherStaysHidden() {
    FakeProjectile arrow = shot("arrow");
    when(viewers.canSee(watcher, arrow)).thenReturn(false);

    RangedProjectiles.resend(arrow, bench.player);
    bench.advance(1);

    verify(viewers, never()).showEntity(any(), any());
  }

  @Test
  void aFireballIsLeftAlone() {
    FakeProjectile fireball = shot("fireball");
    when(viewers.canSee(watcher, fireball)).thenReturn(true);

    RangedProjectiles.resend(fireball, bench.player);
    bench.advance(1);

    verify(viewers, never()).hideEntity(any(), any());
  }

  private FakeProjectile shot(String type) {
    FakeProjectile shot = bench.world.add(new FakeProjectile(Id.minecraft(type),
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    when(viewers.trackingPlayers(shot)).thenReturn(List.of(bench.player, watcher));
    return shot;
  }
}
