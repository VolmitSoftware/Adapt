package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Excavation, second ability: Mole Strike tunnels under soft ground and erupts as a smash. */
class MoleStrikeTest {
  private static final int Y = SignatureBench.Y;
  /** A mace smash from 6 blocks on an unarmoured creature: 6 plus 12 for the first 3 blocks plus 6 for the next 3. */
  private static final double SMASH_FROM_SIX = 24D;
  /** The same from 10 blocks. */
  private static final double SMASH_FROM_TEN = 30D;
  private static final int TRAVEL = 12;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "excavation", SkillExcavation.class);
    k.holdMace();
    k.bench.player.setSneaking(true);
    ground("sand");
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aDiveEruptsUnderAFoeAsASmashFromSixBlocks() {
    MoleStrike ability = k.learn(AbilitySlot.SECOND, 1, MoleStrike.class);
    FakeLiving husk = k.zombie(0.5D, 6.5D);

    use();
    k.bench.advance(TRAVEL + 4);

    assertThat(husk.damageTaken()).isCloseTo(SMASH_FROM_SIX, within(1.0E-6D));
    assertThat(husk.velocity().y()).isGreaterThan(0D);
    assertThat(k.bench.player.location().z()).isCloseTo(6.5D, within(1.0E-6D));
    assertThat(k.bench.player.location().y()).isCloseTo(Y, within(1.0E-6D));
    assertThat(k.bench.ready(ability)).isFalse();
  }

  @Test
  void aHigherLevelTunnelsFartherAndEruptsHarder() {
    k.learn(AbilitySlot.SECOND, 3, MoleStrike.class);
    FakeLiving husk = k.zombie(0.5D, 10.5D);

    use();
    k.bench.advance(TRAVEL + 4);

    assertThat(husk.damageTaken()).isCloseTo(SMASH_FROM_TEN, within(1.0E-6D));
  }

  @Test
  void placedDirtOnThePathStopsTheTunnelBeforeIt() {
    k.learn(AbilitySlot.SECOND, 1, MoleStrike.class);
    FakeLiving husk = k.zombie(0.5D, 6.5D);
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      k.bench.world.set(new BlockPos(0, Y - 1, 3), FakeBlockState.of("dirt"));
      XpProvenance.recordPlacement(k.bench.world.blockAt(0, Y - 1, 3), k.bench.player);
      use();
      k.bench.advance(TRAVEL + 4);
    } finally {
      marks.uninstall();
    }

    assertThat(husk.damageTaken()).isZero();
    assertThat(k.bench.player.location().z()).isCloseTo(2.5D, within(1.0E-6D));
  }

  @Test
  void aClaimThatRefusesTheArrivalStopsTheDive() {
    MoleStrike ability = k.learn(AbilitySlot.SECOND, 1, MoleStrike.class);
    FakeLiving husk = k.zombie(0.5D, 6.5D);
    Protector claim = new Claim();
    AdaptApi.protection().register(claim);
    try {
      use();
      k.bench.advance(TRAVEL + 4);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(husk.damageTaken()).isZero();
    assertThat(k.bench.player.location().z()).isCloseTo(0.5D, within(1.0E-6D));
    assertThat(k.bench.ready(ability)).isTrue();
  }

  @Test
  void theVanillaClientFallbackMovesTheHiddenPlayerUnderTheSurfaceSafely() {
    k.learn(AbilitySlot.SECOND, 1, MoleStrike.class);

    use();
    k.bench.advance(4);

    assertThat(k.bench.player.isInvisible()).isTrue();
    assertThat(k.bench.player.collidable()).isFalse();
    assertThat(k.bench.player.location().y()).isCloseTo(Y - 1D, within(1.0E-6D));
    assertThat(k.bench.player.location().z()).isGreaterThan(0.5D);
    assertThat(k.bench.adapt.post(suffocation()).isCancelled()).isTrue();

    k.bench.advance(TRAVEL);

    assertThat(k.bench.player.isInvisible()).isFalse();
    assertThat(k.bench.player.collidable()).isTrue();
    assertThat(k.bench.adapt.post(suffocation()).isCancelled()).isFalse();
  }

  @Test
  void anEruptionWithNoFoeLeavesNoFallBehind() {
    k.learn(AbilitySlot.SECOND, 1, MoleStrike.class);
    k.bench.player.setFallDistance(20F);

    use();
    k.bench.advance(TRAVEL + 4);

    assertThat(k.bench.player.fallDistance()).isZero();
    assertThat(k.bench.player.location().z()).isCloseTo(6.5D, within(1.0E-6D));
  }

  @Test
  void theStoredHeightIsSpentAtTheEruptionAndNeverReused() {
    k.learn(AbilitySlot.SECOND, 1, MoleStrike.class);
    FakeLiving husk = k.zombie(0.5D, 6.5D);

    use();
    k.bench.advance(TRAVEL + 4);
    use();
    k.bench.advance(TRAVEL + 4);

    assertThat(husk.damageTaken()).isCloseTo(SMASH_FROM_SIX, within(1.0E-6D));
    assertThat(k.bench.player.fallDistance()).isZero();
  }

  @Test
  void stoneUnderfootDoesNothing() {
    MoleStrike ability = k.learn(AbilitySlot.SECOND, 1, MoleStrike.class);
    ground("stone");

    use();
    k.bench.advance(TRAVEL + 4);

    assertThat(k.bench.player.location().z()).isCloseTo(0.5D, within(1.0E-6D));
    assertThat(k.bench.ready(ability)).isTrue();
  }

  private void use() {
    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        k.bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private EntityDamageEvent suffocation() {
    return new EntityDamageEvent(k.bench.player, DamageCause.SUFFOCATION, Id.minecraft("in_wall"), 1D,
        FinalDamage.IDENTITY);
  }

  private void ground(String type) {
    for (int x = -3; x <= 3; x++) {
      for (int z = -2; z <= 15; z++) {
        k.bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of(type));
      }
    }
  }

  /** A claim over the arrival end of the path: moving there is refused, everything else is allowed. */
  private static final class Claim implements Protector {
    @Override
    public String name() {
      return "claim";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.REGION || location.z() < 5D;
    }
  }
}
