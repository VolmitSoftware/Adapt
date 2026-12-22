package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.event.EventSubscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Agility, third ability: Slide Wall raises the held stack behind a slide and folds it back. */
class SlideWallTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private final List<EventSubscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "agility", SkillAgility.class);
  }

  @AfterEach
  void stop() {
    for (EventSubscription subscription : subscriptions) {
      subscription.unsubscribe();
    }
    rig.close();
  }

  private SlideWall learn(int level, int held) {
    SlideWall wall = rig.learn(AbilitySlot.THIRD, level, SlideWall.class);
    FakeItem item = FakeItem.of("stone");
    item.setAmount(held);
    rig.bench.player.holding(item);
    return wall;
  }

  /** Sprints, taps sneak and lets the rise delay pass. */
  private void slide() {
    rig.bench.player.setOnGround(true);
    rig.bench.player.setSprinting(true);
    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, true));
    rig.bench.advance(8);
  }

  private int standing() {
    int found = 0;
    for (int x = -4; x <= 4; x++) {
      for (int z = -6; z <= 0; z++) {
        for (int y = Y; y < Y + 4; y++) {
          found += rig.bench.world.blockAt(x, y, z).type().equals(STONE) ? 1 : 0;
        }
      }
    }
    return found;
  }

  @Test
  void aSlideWithBlocksInHandRaisesAWallBehind() {
    learn(1, 64);

    slide();

    assertThat(standing()).isEqualTo(6);
    assertThat(rig.bench.world.blockAt(0, Y, -2).type()).isEqualTo(STONE);
    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(58);
  }

  @Test
  void theWallNeedsBlocksInHand() {
    learn(1, 64);
    rig.bench.player.holding(FakeItem.of("stick"));

    slide();

    assertThat(standing()).isZero();
  }

  @Test
  void theWallGrowsWithTheLevel() {
    learn(3, 64);

    slide();

    assertThat(standing()).isEqualTo(15);
  }

  @Test
  void theWallFoldsBackIntoTheInventory() {
    learn(1, 64);

    slide();
    rig.bench.advance(120 + 20);

    assertThat(standing()).isZero();
    assertThat(rig.bench.count(STONE)).isEqualTo(64);
  }

  @Test
  void aProtectedCellStaysOpen() {
    learn(1, 64);
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() != 0 || location.blockZ() != -2;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      slide();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(standing()).isEqualTo(4);
    assertThat(rig.bench.world.blockAt(0, Y, -2).isAir()).isTrue();
    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(60);
  }

  @Test
  void aCellHoldingAnotherPlayerStaysOpen() {
    learn(1, 64);
    rig.bench.platform.player("Other", 1.5D, Y, -2.5D);

    slide();

    assertThat(rig.bench.world.blockAt(1, Y, -2).isAir()).isTrue();
    assertThat(standing()).isLessThan(6);
  }

  @Test
  void aBrokenPieceDropsNothingAndRefundsTheOwner() {
    learn(1, 64);
    TemporaryTerrain.register(registrar());
    slide();
    BlockRef piece = rig.bench.world.blockAt(0, Y, -2);

    rig.bench.breakBlock(piece);

    assertThat(rig.bench.world.items()).isEmpty();
    assertThat(rig.bench.count(STONE)).isEqualTo(59);
  }

  @Test
  void aSecondSlideWaitsForTheCooldown() {
    SlideWall wall = learn(1, 64);
    PairCooldowns.set(wall, 8_000L);

    slide();

    assertThat(rig.bench.ready(wall)).isFalse();
    PlayerRef player = rig.bench.player;
    int before = standing();
    rig.bench.adapt.post(new PlayerToggleSneakEvent(player, false));
    slide();
    assertThat(standing()).isEqualTo(before);
  }

  private ContentRegistrar registrar() {
    return (ContentRegistrar) Proxy.newProxyInstance(SlideWallTest.class.getClassLoader(),
        new Class<?>[] {ContentRegistrar.class}, (Object proxy, Method method, Object[] args) -> {
          if (method.getName().equals("listener")) {
            subscriptions.add(AdaptApi.events().subscribe(args[0]));
            return null;
          }
          throw new UnsupportedOperationException(method.getName());
        });
  }
}
