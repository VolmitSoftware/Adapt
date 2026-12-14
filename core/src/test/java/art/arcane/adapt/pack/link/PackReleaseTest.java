package art.arcane.adapt.pack.link;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class PackReleaseTest {
  private final PackArtifact fetched = TestPacks.pack("fetched");
  private final PackArtifact changed = TestPacks.pack("changed");
  private final AtomicInteger refetches = new AtomicInteger();
  private final PackRelease release = new PackRelease("https://example.test/Adapt.Pack.zip", refetches::incrementAndGet);

  @BeforeEach
  void serveTheFetchedCopy() {
    release.serve(fetched.sha1Hex());
  }

  @Test
  void servesOnlyTheFetchedCopyThatIsPublished() {
    assertThat(release.serves(fetched)).isTrue();
    assertThat(release.serves(changed)).isFalse();
    assertThat(release.serves(null)).isFalse();

    release.serve(null);
    assertThat(release.serves(fetched)).isFalse();
  }

  @Test
  void theFirstFailedDownloadBeforeAnyLoadEndsReleaseDeliveryAndAsksForAFetch() {
    assertThat(release.report(fetched, PackState.ACCEPTED)).isFalse();
    assertThat(release.report(fetched, PackState.DOWNLOAD_FAILED)).isTrue();

    assertThat(release.serves(fetched)).isFalse();
    assertThat(refetches).hasValue(1);
    assertThat(release.report(fetched, PackState.DOWNLOAD_FAILED)).isFalse();
    assertThat(refetches).hasValue(1);
  }

  @Test
  void theSameCopyFetchedAgainStaysOffTheReleaseAndANewCopyIsServed() {
    release.report(fetched, PackState.DOWNLOAD_FAILED);

    release.serve(fetched.sha1Hex());
    assertThat(release.serves(fetched)).isFalse();

    release.serve(changed.sha1Hex());
    assertThat(release.serves(changed)).isTrue();
  }

  @Test
  void afterALoadAFailedDownloadIsThePlayersOwn() {
    assertThat(release.report(fetched, PackState.LOADED)).isFalse();
    assertThat(release.report(fetched, PackState.DOWNLOAD_FAILED)).isFalse();

    assertThat(release.serves(fetched)).isTrue();
    assertThat(refetches).hasValue(0);
  }

  @Test
  void declinesAndOtherFailuresKeepTheRelease() {
    assertThat(release.report(fetched, PackState.DECLINED)).isFalse();
    assertThat(release.report(fetched, PackState.FAILED)).isFalse();
    assertThat(release.report(changed, PackState.DOWNLOAD_FAILED)).isFalse();

    assertThat(release.serves(fetched)).isTrue();
  }
}
