package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Herbalism, second ability: Bramble Throw holds the creature a thrown berry hits and the hostiles beside it. */
class BrambleThrowTest {
  private static final int Y = SignatureBench.Y;
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private Clock clock;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "herbalism", SkillHerbalism.class);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(rig.bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private BrambleThrow armed(int level) {
    BrambleThrow throwing = rig.learn(AbilitySlot.SECOND, level, BrambleThrow.class);
    rig.adaptation("architect", ArchitectBrickbat.class, 1);
    FakeItem berries = FakeItem.of("sweet_berries");
    berries.setAmount(20);
    rig.bench.player.holding(berries);
    return throwing;
  }

  private void throwAt(LivingRef target) {
    swing();
    for (var ball : rig.balls()) {
      rig.bench.adapt.post(new ProjectileHitEvent(ball, target, null, null));
    }
  }

  private void swing() {
    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private Protector refusing(ProtectionCheck refused) {
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "pvp";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != refused;
      }
    };
    AdaptApi.protection().register(claim);
    return claim;
  }

  @Test
  void aBerryThrowHoldsTheTarget() {
    armed(1);
    FakeLiving zombie = rig.zombie(0.5D, Y, 5.5D);

    throwAt(zombie);

    assertThat(Roots.rooted(zombie)).isTrue();
    assertThat(rig.bench.world.blockAt(0, Y, 5).type()).isEqualTo(Id.minecraft("sweet_berry_bush"));
    rig.bench.advance(41);
    assertThat(rig.bench.world.blockAt(0, Y, 5).isAir()).isTrue();
  }

  @Test
  void cobwebsNoLongerTrigger() {
    armed(1);
    rig.bench.player.holding(FakeItem.of("cobweb"));

    swing();

    assertThat(rig.balls()).isEmpty();
  }

  @Test
  void aHeldBushCannotBeHarvested() {
    armed(1);
    FakeLiving zombie = rig.zombie(0.5D, Y, 5.5D);
    throwAt(zombie);
    BlockRef bush = rig.bench.world.blockAt(0, Y, 5);

    PlayerInteractEvent pick = rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player,
        InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, rig.bench.player.inventory().mainHand(), bush, BlockFace.UP,
        bush.center().position(), UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(pick.useBlock()).isEqualTo(UseResult.DENY);
  }

  @Test
  void theSameMobIsImmuneForEightSecondsAfterItWasHeld() throws ReflectiveOperationException {
    BrambleThrow throwing = armed(1);
    Field cooldown = PairAbility.Config.class.getDeclaredField("cooldownMillisByLevel");
    cooldown.setAccessible(true);
    cooldown.set(throwing.getConfig(), new long[]{0L, 0L, 0L});
    FakeLiving zombie = rig.zombie(0.5D, Y, 5.5D);
    throwAt(zombie);
    assertThat(Roots.rooted(zombie)).isTrue();
    Roots.release(zombie);
    clock.advance(3_100L);

    throwAt(zombie);
    assertThat(Roots.rooted(zombie)).isFalse();

    clock.advance(5_500L);
    throwAt(zombie);
    assertThat(Roots.rooted(zombie)).isTrue();
  }

  @Test
  void bossesAreSlowedAndNeverHeld() {
    armed(1);
    FakeLiving wither = rig.zombie(0.5D, Y, 5.5D);
    wither.trait(EntityTrait.BOSS);

    throwAt(wither);

    assertThat(Roots.rooted(wither)).isFalse();
    assertThat(wither.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void playersAreSlowedNeverHeldAndOnlyWherePvpAllows() {
    armed(1);
    FakePlayer other = rig.bench.platform.player("Other", 0.5D, Y, 5.5D);

    throwAt(other);
    assertThat(other.hasEffect(SLOWNESS)).isTrue();
    assertThat(Roots.rooted(other)).isFalse();

    FakePlayer safe = rig.bench.platform.player("Safe", 6.5D, Y, 5.5D);
    clock.advance(3_100L);
    Protector pvp = refusing(ProtectionCheck.PVP);
    try {
      throwAt(safe);
    } finally {
      AdaptApi.protection().unregister(pvp);
    }
    assertThat(safe.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aFirstLevelThrowHoldsOnlyTheCreatureHit() {
    armed(1);
    FakeLiving hit = rig.zombie(0.5D, Y, 5.5D);
    FakeLiving beside = rig.zombie(1.5D, Y, 5.5D);

    throwAt(hit);

    assertThat(Roots.rooted(hit)).isTrue();
    assertThat(Roots.rooted(beside)).isFalse();
  }

  @Test
  void aThirdLevelThrowAlsoHoldsHostilesWithinTwoBlocks() {
    armed(3);
    FakeLiving hit = rig.zombie(0.5D, Y, 5.5D);
    FakeLiving beside = rig.zombie(1.5D, Y, 5.5D);
    FakeLiving near = rig.zombie(2.5D, Y, 5.5D);
    FakeLiving far = rig.zombie(8.5D, Y, 5.5D);

    throwAt(hit);

    assertThat(Roots.rooted(hit)).isTrue();
    assertThat(Roots.rooted(beside)).isTrue();
    assertThat(Roots.rooted(near)).isTrue();
    assertThat(Roots.rooted(far)).isFalse();
  }

  @Test
  void withoutTheAbilityNothingIsThrown() {
    rig.adaptation("architect", ArchitectBrickbat.class, 1);
    rig.bench.player.holding(FakeItem.of("sweet_berries"));

    swing();

    assertThat(rig.balls()).isEmpty();
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
