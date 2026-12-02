package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A stack a wolf delivered is never fetched again, and the owner's own drops pay nothing. */
class TamingFetchDeliveryTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer owner;
  private TestAdapt adapt;
  private TameFetcher fetcher;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    owner = platform.player("Owner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    adapt.join(owner);
    TamingFetch fetch = (TamingFetch) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(TamingFetch.ID);
    fetcher = new TameFetcher(fetch, (PlayerRef ignored) -> {
    });
  }

  @AfterEach
  void stop() {
    fetcher.close();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aDeliveredStackIsNotFetchedAgain() {
    ItemEntityRef dropped = platform.world().dropItem(new Vec3(3D, 61D, 0.5D), FakeItem.of("dirt"));
    ItemEntityRef delivered = TameFetcher.deliver(platform.world(), new Vec3(1.5D, 61D, 0.5D), FakeItem.of("dirt"),
        owner.uuid());

    assertThat(fetcher.isFetchable(dropped, owner.uuid())).isTrue();
    assertThat(fetcher.isFetchable(delivered, owner.uuid())).isFalse();
  }

  @Test
  void onlyStacksTheOwnerDidNotThrowPay() {
    ItemEntityRef found = platform.world().dropItem(new Vec3(3D, 61D, 0.5D), FakeItem.of("dirt"));
    ItemEntityRef thrown = platform.world().dropItem(new Vec3(3D, 61D, 0.5D), FakeItem.of("dirt"));
    thrown.setThrower(owner.uuid());

    assertThat(TameFetcher.paysFor(found, owner.uuid())).isTrue();
    assertThat(TameFetcher.paysFor(thrown, owner.uuid())).isFalse();
  }
}
