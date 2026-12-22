package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemPathing;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** A fighting golem that cannot reach its target lays a temporary ramp up to it and climbs. */
class SiegeLadderTest extends GolemAbilityTest {
  private static final int Y = SignatureBench.Y;
  private static final Id RAMP = Id.minecraft("bamboo_mosaic");
  private final AtomicLong stuckMillis = new AtomicLong(2_500L);
  private MockedStatic<GolemPathing> pathing;

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillArchitect.class;
  }

  @Override
  String partner() {
    return "architect";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @BeforeEach
  void ground() {
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 12; z++) {
        bench.world.set(x, Y - 1, z, "stone");
      }
    }
    pathing = mockStatic(GolemPathing.class, CALLS_REAL_METHODS);
    pathing.when(() -> GolemPathing.unreachableMillis(any(GolemHandle.class), any(LivingRef.class)))
        .thenAnswer(invocation -> stuckMillis.get());
  }

  @AfterEach
  void closePathing() {
    pathing.close();
  }

  @Test
  void aStuckGolemLaysARampAndClimbsAtLevelOne() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    FakeLiving target = onPillar(5, 4);
    golem.mob().setTarget(target);

    scan();
    bench.advance(40);

    assertThat(rampBlocks()).isGreaterThanOrEqualTo(3);
    assertThat(golem.mob().pathedTo()).isNotNull();
    assertThat(golem.mob().pathedTo().blockY()).isEqualTo(Y + 4);
  }

  @Test
  void aTargetItCanReachGetsNoRamp() {
    learn(1);
    stuckMillis.set(500L);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    golem.mob().setTarget(onPillar(5, 4));

    scan();
    bench.advance(40);

    assertThat(rampBlocks()).isZero();
  }

  @Test
  void aLedgeAboveTheLevelOneReachIsLeftAlone() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    golem.mob().setTarget(onPillar(7, 8));

    scan();
    bench.advance(60);

    assertThat(rampBlocks()).isZero();
  }

  @Test
  void levelThreeReachesTheTallerLedge() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    golem.mob().setTarget(onPillar(7, 8));

    scan();
    bench.advance(60);

    assertThat(rampBlocks()).isGreaterThanOrEqualTo(6);
    assertThat(golem.mob().pathedTo()).isNotNull();
    assertThat(golem.mob().pathedTo().blockY()).isEqualTo(Y + 8);
  }

  @Test
  void aClaimedCellGivesUpTheRampForThatTarget() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    golem.mob().setTarget(onPillar(5, 4));
    Protector claim = noBuilding();
    AdaptApi.protection().register(claim);
    try {
      scan();
      bench.advance(40);
    } finally {
      AdaptApi.protection().unregister(claim);
    }
    scan();
    bench.advance(40);

    assertThat(rampBlocks()).isZero();
  }

  @Test
  void theRampDropsNothingAndGoesAfterTheFight() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    golem.mob().setTarget(onPillar(5, 4));
    scan();
    bench.advance(40);
    int built = rampBlocks();

    golem.mob().setTarget(null);
    bench.advance(150);
    int heldThroughFade = rampBlocks();
    bench.advance(120);

    assertThat(built).isPositive();
    assertThat(heldThroughFade).isEqualTo(built);
    assertThat(rampBlocks()).isZero();
    assertThat(bench.count(RAMP)).isZero();
  }

  @Test
  void theOwnerLoggingOutTakesTheRampDownAtOnce() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    golem.mob().setTarget(onPillar(5, 4));
    scan();
    bench.advance(40);
    int built = rampBlocks();

    bench.player.setOnline(false);
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(2);

    assertThat(built).isPositive();
    assertThat(rampBlocks()).isZero();
  }

  @Test
  void theFirstHitFromTheTopLandsHarderOnce() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    FakeLiving target = onPillar(5, 4);
    golem.mob().setTarget(target);
    scan();
    bench.advance(40);
    golem.mob().moveTo(golem.mob().pathedTo());

    EntityDamageByEntityEvent first = rig.strike(target, golem.mob(), 10D);
    EntityDamageByEntityEvent second = rig.strike(target, golem.mob(), 10D);

    assertThat(first.damage()).isCloseTo(15D, within(1.0E-6D));
    assertThat(second.damage()).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityNoRampIsLaid() {
    mutateOnly();
    GolemRig.Golem guard = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    guard.mob().setTarget(onPillar(5, 4));
    scan();
    bench.advance(40);

    assertThat(rampBlocks()).isZero();
  }

  private void scan() {
    handler(SiegeLadder.class).scan(bench.player);
  }

  /** A zombie standing on a stone pillar {@code height} blocks tall at ({@code x}, 0). */
  private FakeLiving onPillar(int x, int height) {
    for (int y = Y; y < Y + height; y++) {
      bench.world.set(x, y, 0, "stone");
    }
    FakeLiving target = new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, x + 0.5D, Y + height, 0.5D));
    target.trait(EntityTrait.MONSTER);
    target.trait(EntityTrait.ENEMY);
    bench.world.add(target);
    target.setHealth(20D);
    bench.platform.host().track(target);
    return target;
  }

  private int rampBlocks() {
    int count = 0;
    for (int x = -12; x <= 12; x++) {
      for (int y = Y - 1; y <= Y + 12; y++) {
        for (int z = -12; z <= 12; z++) {
          count += bench.world.blockAt(x, y, z).type().equals(RAMP) ? 1 : 0;
        }
      }
    }
    return count;
  }

  private static Protector noBuilding() {
    return new Protector() {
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
        return check != ProtectionCheck.BLOCK_PLACE;
      }
    };
  }
}
