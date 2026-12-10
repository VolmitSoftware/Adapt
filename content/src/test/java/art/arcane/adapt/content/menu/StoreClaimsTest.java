package art.arcane.adapt.content.menu;

import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StoreClaimsTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private final UUID viewer = UUID.randomUUID();
  private final UUID other = UUID.randomUUID();
  private final Object store = UUID.randomUUID();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of());
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void aViewerHoldsOneStoreUntilItIsReleased() {
    StoreClaims.Claim claim = StoreClaims.claim(viewer, store);

    assertThat(claim).isNotNull();
    assertThat(StoreClaims.claim(viewer, UUID.randomUUID())).isNull();
    assertThat(StoreClaims.busy(viewer)).isTrue();

    claim.release();

    assertThat(StoreClaims.busy(viewer)).isFalse();
    assertThat(StoreClaims.claim(viewer, store)).isNotNull();
  }

  @Test
  void aHeldStoreRefusesEveryOtherViewer() {
    StoreClaims.Claim claim = StoreClaims.claim(viewer, store);

    assertThat(StoreClaims.claim(other, store)).isNull();

    claim.release();
    assertThat(StoreClaims.claim(other, store)).isNotNull();
  }

  @Test
  void releasingTwiceLeavesALaterClaimInPlace() {
    StoreClaims.Claim first = StoreClaims.claim(viewer, store);
    first.release();
    StoreClaims.Claim second = StoreClaims.claim(viewer, store);

    first.release();

    assertThat(second.active()).isTrue();
    assertThat(StoreClaims.claim(other, store)).isNull();
  }

  @Test
  void aClaimThatNeverShowsAViewLapses() {
    StoreClaims.claim(viewer, store);

    platform.scheduler().advance((int) StoreClaims.PENDING_TICKS);

    assertThat(StoreClaims.claim(other, store)).isNotNull();
  }

  @Test
  void aClaimLastsWhileItsViewIsOpenAndLapsesWhenItIsNot() {
    StoreClaims.Claim claim = StoreClaims.claim(viewer, store);
    Window window = new Window();
    claim.shown(window);
    platform.scheduler().advance((int) StoreClaims.PENDING_TICKS);

    assertThat(StoreClaims.claim(other, store)).isNull();

    window.open = false;
    assertThat(StoreClaims.claim(other, store)).isNotNull();
  }

  private static final class Window implements StorageView {
    private boolean open = true;

    @Override
    public PlayerRef viewer() {
      return null;
    }

    @Override
    public InventoryRef inventory() {
      return null;
    }

    @Override
    public int size() {
      return 9;
    }

    @Override
    public boolean isOpen() {
      return open;
    }

    @Override
    public void close() {
      open = false;
    }
  }
}
