package art.arcane.adapt.content.item;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.platform.item.ItemRef;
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

/** A shield flash ends on the stack it was drawn on, wherever that stack went. */
class ItemVariantsTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;

  @BeforeEach
  void start() {
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public boolean registered() {
        return true;
      }
    });
    platform = TestPlatform.builder(data).build();
    player = platform.player("Blocker", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of());
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(DeclaredContent.class);
    adapt.close();
  }

  @Test
  void aFlashedShieldSwappedToTheOtherHandStillLosesTheFlash() {
    player.inventory().setOffHand(FakeItem.of("shield"));

    ItemVariants.flashShield(player, ItemVariants.ARROW_RIPOSTE, 40);
    assertThat(ItemVariants.shows(player.inventory().offHand(), ItemVariants.ARROW_RIPOSTE)).isTrue();
    ItemRef shield = player.inventory().offHand();
    player.inventory().setOffHand(FakeItem.empty());
    player.inventory().setMainHand(shield);
    platform.scheduler().advance(41);

    assertThat(player.inventory().mainHand().itemModel()).isNull();
  }

  @Test
  void aFlashedShieldThatMissedItsRestoreFlashesAgainOnceItsTimeIsUp() throws InterruptedException {
    player.inventory().setOffHand(FakeItem.of("shield"));
    ItemVariants.flashShield(player, ItemVariants.ARROW_RIPOSTE, 1);
    ItemRef shield = player.inventory().offHand();
    player.inventory().setOffHand(FakeItem.empty());
    platform.scheduler().advance(2);
    Thread.sleep(60L);
    player.inventory().setOffHand(shield);

    ItemVariants.flashShield(player, ItemVariants.GUARDBREAKER, 40);

    assertThat(ItemVariants.shows(player.inventory().offHand(), ItemVariants.GUARDBREAKER)).isTrue();
  }
}
