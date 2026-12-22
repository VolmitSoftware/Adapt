package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Excavation, first ability: Go to Ground digs you under while hunted and bursts up into an ambush. */
class GoToGroundTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;
  private List<AdaptEffectEvent> cues;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "excavation", SkillExcavation.class);
    hunter.bench.world.set(new BlockPos(0, Y - 3, 0), FakeBlockState.of("stone"));
    hunter.bench.player.holding(FakeItem.tool("iron_shovel", 250));
    cues = hunter.cues(HunterPairCues.GO_TO_GROUND);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.FIRST, level);
    hunter.bench.upgrade("excavation", Landshaper.class, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 3);
    ground("dirt");
  }

  private void ground(String type) {
    hunter.bench.world.set(new BlockPos(0, Y - 1, 0), FakeBlockState.of(type));
    hunter.bench.world.set(new BlockPos(0, Y - 2, 0), FakeBlockState.of(type));
  }

  private Id at(int y) {
    return hunter.bench.world.blockAt(0, y, 0).type();
  }

  private HunterMob hunters() {
    HunterMob zombie = hunter.zombie(3.5D, 0.5D);
    zombie.setTarget(hunter.bench.player);
    return zombie;
  }

  private BlockBreakEvent dig() {
    hunter.bench.player.setSneaking(true);
    return hunter.bench.breakBlock(hunter.bench.world.blockAt(0, Y - 1, 0));
  }

  private double playerY() {
    return hunter.bench.player.location().y();
  }

  private int stacks(HunterMob mob) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), mob.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }

  @Test
  void aSneakDigWhileHuntedSinksYouLosesTheMobAndHealsStrongerAtLevelOne() {
    learn(1);
    HunterMob zombie = hunters();

    BlockBreakEvent dug = dig();

    assertThat(dug.isCancelled()).isTrue();
    assertThat(playerY()).isEqualTo(Y - 2D);
    assertThat(at(Y)).isEqualTo(Id.minecraft("dirt"));
    assertThat(at(Y - 1)).isEqualTo(Id.minecraft("air"));
    assertThat(at(Y - 2)).isEqualTo(Id.minecraft("air"));
    assertThat(zombie.target()).isNull();
    EffectInstance regeneration = hunter.bench.player.effect(HunterKit.REGENERATION);
    assertThat(regeneration).isNotNull();
    assertThat(regeneration.amplifier()).isEqualTo(1);
    assertThat(cues).hasSize(1);
  }

  @Test
  void aFrenzyRegenerationRunsOneLevelStronger() {
    learn(1);
    hunters();
    hunter.bench.player.addEffect(EffectInstance.of(HunterKit.REGENERATION, 200, 0));

    dig();

    assertThat(hunter.bench.player.effect(HunterKit.REGENERATION).amplifier()).isEqualTo(1);
    assertThat(hunter.bench.player.effect(HunterKit.REGENERATION).durationTicks()).isGreaterThan(100);
  }

  @Test
  void theTimeoutRestoresEveryBlockAndBurstsTheGroundOpen() {
    learn(1);
    HunterMob near = hunters();
    near.teleport(new Loc(hunter.bench.world, 2.5D, Y, 0.5D), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);
    HunterMob far = hunter.zombie(9.5D, 0.5D);

    dig();
    hunter.bench.advance(65);

    assertThat(playerY()).isEqualTo(Y);
    assertThat(at(Y)).isEqualTo(Id.minecraft("air"));
    assertThat(at(Y - 1)).isEqualTo(Id.minecraft("dirt"));
    assertThat(at(Y - 2)).isEqualTo(Id.minecraft("dirt"));
    assertThat(near.velocity().y()).isEqualTo(0.6D);
    assertThat(far.velocity().y()).isZero();
    assertThat(cues).hasSize(1);
  }

  @Test
  void theLevelKeepsYouUnderLongerAndRaisesTheAmbush() {
    learn(3);
    HunterMob zombie = hunters();

    dig();
    hunter.bench.advance(65);
    assertThat(playerY()).isEqualTo(Y - 2D);
    hunter.bench.advance(40);
    assertThat(playerY()).isEqualTo(Y);

    hunter.hit(zombie, 4D);
    assertThat(stacks(zombie)).isGreaterThanOrEqualTo(6);
  }

  @Test
  void theAmbushHitOpensTheRampAndOnlyTheFirstHitCounts() {
    learn(1);
    HunterMob zombie = hunters();
    dig();
    hunter.bench.advance(65);

    hunter.hit(zombie, 4D);
    int first = stacks(zombie);
    HunterMob other = hunter.zombie(-2.5D, 0.5D);
    hunter.hit(other, 4D);

    assertThat(first).isGreaterThanOrEqualTo(4);
    assertThat(stacks(other)).isLessThan(4);
  }

  @Test
  void jumpingBringsYouUpOnlyAfterTheMinimumTime() {
    learn(1);
    hunters();
    dig();

    hunter.bench.adapt.post(new PlayerJumpEvent(hunter.bench.player, hunter.bench.player.location()));
    assertThat(playerY()).isEqualTo(Y - 2D);
    hunter.bench.advance(15);
    hunter.bench.adapt.post(new PlayerJumpEvent(hunter.bench.player, hunter.bench.player.location()));

    assertThat(playerY()).isEqualTo(Y);
    assertThat(at(Y - 1)).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void aDigWithNoHunterOnYouStaysAnOrdinaryShaft() {
    learn(1);
    hunter.zombie(3.5D, 0.5D);

    BlockBreakEvent dug = dig();

    assertThat(dug.isCancelled()).isFalse();
    assertThat(playerY()).isEqualTo(Y);
    assertThat(cues).isEmpty();
  }

  @Test
  void takingAHitDoesNotSinkYouAnyMore() {
    learn(1);
    hunters();

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(playerY()).isEqualTo(Y);
    assertThat(at(Y - 1)).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void theCooldownStopsASecondDiveRightAfterTheFirst() {
    learn(1);
    hunters();
    dig();
    hunter.bench.advance(65);

    BlockBreakEvent again = dig();

    assertThat(again.isCancelled()).isFalse();
    assertThat(playerY()).isEqualTo(Y);
  }

  @Test
  void stoneHoldsYouUp() {
    learn(1);
    hunters();
    ground("stone");

    dig();

    assertThat(playerY()).isEqualTo(Y);
  }

  @Test
  void aProtectedPlaceCannotBeDugUnder() {
    learn(1);
    hunters();
    NoDigging claim = new NoDigging();
    AdaptApi.protection().register(claim);
    try {
      dig();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(playerY()).isEqualTo(Y);
    assertThat(at(Y - 1)).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void quittingUnderLeavesYouOnTheSurfaceWithTheGroundClosed() {
    learn(1);
    hunters();
    dig();

    hunter.bench.adapt.post(new PlayerQuitEvent(hunter.bench.player));
    hunter.bench.player.setOnline(false);

    assertThat(playerY()).isEqualTo(Y);
    assertThat(at(Y)).isEqualTo(Id.minecraft("air"));
    assertThat(at(Y - 1)).isEqualTo(Id.minecraft("dirt"));
    assertThat(at(Y - 2)).isEqualTo(Id.minecraft("dirt"));
  }

  /** A claim plugin that lets nobody break blocks. */
  private static final class NoDigging implements Protector {
    @Override
    public String name() {
      return "no-digging";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                          @Nullable Id adaptation) {
      return check != ProtectionCheck.BLOCK_BREAK;
    }
  }
}
