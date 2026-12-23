package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Architect, second ability: Mortar Bash slams a bashed target into masonry and bricks a mob in. */
class MortarBashTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "architect", SkillArchitect.class);
    for (int x = -6; x <= 6; x++) {
      for (int z = -4; z <= 8; z++) {
        shield.bench.world.set(x, Y - 1, z, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBulwarkBashLaysABackstopBricksTheMobInAndHitsHarder() {
    MortarBash bash = learn(1);
    carry(64);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);
    shield.bench.advance(3);

    assertThat(target.damageTaken()).isCloseTo(4D, within(1.0E-6D));
    assertThat(stone(0, 3)).isTrue();
    assertThat(stone(-1, 2)).isTrue();
    assertThat(stone(1, 2)).isTrue();
    assertThat(stone(0, 1)).isTrue();
    assertThat(bricks()).isEqualTo(5);
    assertThat(carried()).isEqualTo(59);
    assertThat(shield.bench.ready(bash)).isTrue();
  }

  @Test
  void aMobHitAtTheEdgeOfItsBlockIsStillBrickedInWhole() {
    learn(1);
    carry(64);
    FakeLiving target = shield.bench.world.add(new LateMover(new Loc(shield.bench.world, 0.9D, Y, 2.1D)));

    shield.bash(target, 4D);
    shield.bench.advance(5);

    assertThat(bricks()).isEqualTo(5);
  }

  @Test
  void aTemperedAegisBashTriggersItToo() {
    learn(1);
    shield.learn("blocking", BlockingBulwarkBash.class, 5);
    carry(64);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    BashLanded.post(shield.bench.player, target, BashLanded.Source.TEMPERED_AEGIS);
    shield.bench.advance(3);

    assertThat(target.damageTaken()).isCloseTo(4D, within(1.0E-6D));
    assertThat(bricks()).isEqualTo(5);
  }

  @Test
  void aWallAlreadyBehindTheTargetIsUsedInsteadOfLayingOne() {
    learn(1);
    carry(64);
    shield.bench.world.set(0, Y, 3, "dirt");
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);
    shield.bench.advance(3);

    assertThat(stone(0, 3)).isFalse();
    assertThat(bricks()).isEqualTo(4);
    assertThat(carried()).isEqualTo(60);
  }

  @Test
  void theCellFoldsBackAfterTwoSecondsAtLevelOne() {
    learn(1);
    carry(64);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    shield.bash(target, 4D);

    shield.bench.advance(35);
    assertThat(bricks()).isEqualTo(5);
    shield.bench.advance(10);

    assertThat(bricks()).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void theTopLevelSlamsHarderAndHoldsTheCellFourSeconds() {
    learn(3);
    carry(64);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    shield.bash(target, 4D);

    shield.bench.advance(70);
    assertThat(bricks()).isEqualTo(5);
    shield.bench.advance(15);

    assertThat(target.damageTaken()).isCloseTo(8D, within(1.0E-6D));
    assertThat(bricks()).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void aPlayerIsHitAndSlowedForASecondButNeverBricked() {
    learn(1);
    carry(64);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, 2.5D);

    shield.bash(rival, 4D);
    shield.bench.advance(3);

    assertThat(rival.damageTaken()).isCloseTo(4D, within(1.0E-6D));
    assertThat(rival.hasEffect(SLOWNESS)).isTrue();
    assertThat(rival.effect(SLOWNESS).amplifier()).isGreaterThanOrEqualTo(1);
    assertThat(bricks()).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void withoutBlocksTheSlamIsDamageOnly() {
    learn(1);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);
    shield.bench.advance(3);

    assertThat(target.damageTaken()).isCloseTo(4D, within(1.0E-6D));
    assertThat(bricks()).isZero();
  }

  @Test
  void aBossIsNeverBricked() {
    learn(1);
    carry(64);
    FakeLiving boss = shield.zombie(0.5D, 2.5D);
    boss.trait(EntityTrait.BOSS);

    shield.bash(boss, 4D);
    shield.bench.advance(3);

    assertThat(bricks()).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void spotsThePlayerMayNotBuildOnAreSkipped() {
    learn(1);
    carry(64);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    Protector claim = new NoBuilding();
    AdaptApi.protection().register(claim);
    try {
      shield.bash(target, 4D);
      shield.bench.advance(3);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(target.damageTaken()).isCloseTo(4D, within(1.0E-6D));
    assertThat(bricks()).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void bricksLeftByACrashAreClearedOnChunkLoadAndPaidBackOnce() throws ReflectiveOperationException {
    MortarBash bash = learn(1);
    carry(64);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    shield.bash(target, 4D);
    shield.bench.advance(3);
    assertThat(carried()).isEqualTo(59);

    crash(bash);
    for (int chunkX = -1; chunkX <= 0; chunkX++) {
      shield.bench.adapt.post(new ChunkEvent(shield.bench.world, new ChunkPos(chunkX, 0), ChunkEvent.Phase.LOAD, false));
    }
    shield.bench.advance(2);
    assertThat(bricks()).isZero();
    assertThat(carried()).isEqualTo(59);

    shield.bench.adapt.post(new PlayerJoinEvent(shield.bench.player));
    assertThat(carried()).isEqualTo(64);
    shield.bench.adapt.post(new PlayerJoinEvent(shield.bench.player));
    assertThat(carried()).isEqualTo(64);
  }

  private MortarBash learn(int level) {
    return shield.ability(AbilitySlot.SECOND, level, MortarBash.class);
  }

  private void carry(int stone) {
    shield.bench.player.inventory().setItem(20, new FakeItem(STONE, stone));
  }

  private int carried() {
    int total = 0;
    for (ItemRef stack : shield.bench.player.inventory().contents()) {
      total += stack.type().equals(STONE) ? stack.amount() : 0;
    }
    return total;
  }

  /** A mob whose teleport is carried out two ticks later, as Paper does it. */
  private static final class LateMover extends FakeLiving {
    private LateMover(Loc at) {
      super(Id.minecraft("zombie"), at);
    }

    @Override
    public CompletableFuture<Boolean> teleport(Loc destination, TeleportCause cause) {
      CompletableFuture<Boolean> done = new CompletableFuture<>();
      AdaptApi.scheduler().runGlobal(() -> {
        moveTo(destination);
        done.complete(true);
      }, 2);
      return done;
    }
  }

  private boolean stone(int x, int z) {
    return shield.bench.world.blockAt(x, Y, z).type().equals(STONE);
  }

  /** Stone standing around the target's column, floor to roof. */
  private int bricks() {
    int count = 0;
    for (int x = -3; x <= 3; x++) {
      for (int y = Y; y <= Y + 3; y++) {
        for (int z = 0; z <= 5; z++) {
          count += shield.bench.world.blockAt(x, y, z).type().equals(STONE) ? 1 : 0;
        }
      }
    }
    return count;
  }

  /** Forgets the ability's in-memory state without restoring a block, as a crash does. */
  private static void crash(MortarBash bash) throws ReflectiveOperationException {
    Field caged = MortarBash.class.getDeclaredField("cages");
    caged.setAccessible(true);
    ((Map<?, ?>) caged.get(bash)).clear();
    Field terrain = MortarBash.class.getDeclaredField("terrain");
    terrain.setAccessible(true);
    Object held = terrain.get(bash);
    for (String name : List.of("cells", "leases")) {
      Field field = held.getClass().getDeclaredField(name);
      field.setAccessible(true);
      ((Map<?, ?>) field.get(held)).clear();
    }
  }

  /** Refuses every block placement. */
  private static final class NoBuilding implements Protector {
    @Override
    public String name() {
      return "nobuild";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
