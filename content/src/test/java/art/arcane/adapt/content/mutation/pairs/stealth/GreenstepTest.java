package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Herbalism, second ability: Greenstep steps you into plant cover you can see, hidden. */
class GreenstepTest {
  private static final int Y = SignatureBench.Y;
  private static final float EAST = -90F;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Greenstep step;
  private Subscription blind = Subscription.NONE;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    blind.cancel();
    bench.close();
  }

  private void learn(int level) {
    bench.ability("stealth", "herbalism", AbilitySlot.SECOND, level);
    step = bench.handler("stealth", "herbalism", AbilitySlot.SECOND, Greenstep.class);
    bench.upgrade("stealth", PhantomDecoy.class, 1);
    bench.player.moveTo(new Loc(bench.world, 0.5D, Y, 0.5D).withRotation(EAST, 0F));
  }

  /** A patch of {@code plant} standing on stone at {@code x} along the line of sight. */
  private void cover(int x, String plant) {
    bench.world.set(x, Y, 0, "stone");
    bench.world.set(x, Y + 1, 0, plant);
  }

  private PlayerSwapHandItemsEvent press() {
    bench.player.setSneaking(true);
    PlayerSwapHandItemsEvent event = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));
    bench.advance(2);
    return event;
  }

  private double x() {
    return bench.player.location().x();
  }

  @Test
  void aPressStepsIntoVisibleGrassAndVeilsYou() {
    learn(1);
    cover(10, "short_grass");

    assertThat(press().isCancelled()).isTrue();

    assertThat(x()).isEqualTo(10.5D);
    assertThat(bench.player.location().y()).isEqualTo(Y + 1D);
    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void theFirstLevelCannotReachTwentyBlocks() {
    learn(1);
    cover(20, "short_grass");

    assertThat(press().isCancelled()).isFalse();

    assertThat(x()).isEqualTo(0.5D);
  }

  @Test
  void theSecondLevelReachesTwentyBlocks() {
    learn(2);
    cover(20, "short_grass");

    press();

    assertThat(x()).isEqualTo(20.5D);
  }

  @Test
  void reachAndCooldownScaleWithTheLevel() {
    learn(1);

    assertThat(step.getConfig().rangeByLevel).containsExactly(16D, 24D, 32D);
    assertThat(step.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(step.cooldownMillis(2)).isEqualTo(8_000L);
    assertThat(step.cooldownMillis(3)).isEqualTo(6_000L);
  }

  @Test
  void cropsAreDestinationsToo() {
    learn(1);
    cover(6, "wheat");
    press();
    assertThat(x()).as("crops").isEqualTo(6.5D);
  }

  @Test
  void leavesAreSteppedOntoFromTheNearSide() {
    learn(1);
    bench.world.set(7, Y, 0, "stone");
    bench.world.set(8, Y, 0, "stone");
    bench.world.set(8, Y + 1, 0, "oak_leaves");

    press();

    assertThat(x()).isEqualTo(7.5D);
  }

  @Test
  void aWallBetweenYouAndTheGrassRefusesTheStep() {
    learn(1);
    cover(10, "short_grass");
    bench.world.set(5, Y + 1, 0, "stone");

    assertThat(press().isCancelled()).isFalse();

    assertThat(x()).isEqualTo(0.5D);
  }

  @Test
  void coverWithoutTwoBlocksOfHeadroomRefusesTheStep() {
    learn(1);
    cover(10, "short_grass");
    bench.world.set(10, Y + 2, 0, "stone");

    assertThat(press().isCancelled()).isFalse();

    assertThat(x()).isEqualTo(0.5D);
  }

  @Test
  void bareGroundIsNotACoverToStepInto() {
    learn(1);
    bench.world.set(10, Y, 0, "stone");

    assertThat(press().isCancelled()).isFalse();

    assertThat(x()).isEqualTo(0.5D);
  }

  @Test
  void mobsHuntingYouWhereYouLeftLoseYou() {
    learn(1);
    cover(10, "short_grass");
    StealthPairMob hunter = PairTests.mob(bench);
    hunter.setTarget(bench.player);

    press();
    bench.advance(3);

    assertThat(x()).isEqualTo(10.5D);
    assertThat(hunter.target()).isNull();
  }

  /** Steps into grass and lets the veil go, with a creature beside the arrival that is blind to the player. */
  private StealthPairMob arrived() {
    bench.upgrade("stealth", DeathMark.class, 1);
    step.getConfig().veilTicks = 10;
    cover(10, "short_grass");
    press();
    bench.advance(15);
    StealthVeil.unveil(bench.player);
    bench.player.setSneaking(false);
    StealthPairMob mob = StealthPairMob.at(bench.world, 11.5D, Y + 1, 0.5D);
    mob.moveTo(mob.location().withRotation(90F, 0F));
    mob.setHealth(20D);
    blind = StealthCore.blindTo((PlayerRef player, LivingRef observer) -> observer.uuid().equals(mob.uuid()));
    return mob;
  }

  @Test
  void theFirstHitOnAnUnawareCreatureWithinTwoSecondsIsADeathMarkOpening() {
    learn(1);
    StealthPairMob mob = arrived();

    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isEqualTo(20D);
  }

  @Test
  void aHitAfterTheWindowIsOrdinary() {
    learn(1);
    step.getConfig().openingWindowMillis = -1L;
    StealthPairMob mob = arrived();

    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isEqualTo(4D * StealthKit.core().backstabMultiplier(bench.player));
  }

  @Test
  void aClaimYouCannotEnterRefusesTheStep() {
    learn(1);
    cover(10, "short_grass");
    Protector claim = new ClaimEast(5D);
    AdaptApi.protection().register(claim);
    try {
      assertThat(press().isCancelled()).isFalse();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(x()).isEqualTo(0.5D);
  }

  @Test
  void aStandingDecoyKeepsThePress() {
    learn(1);
    cover(10, "short_grass");
    PairTests.decoy(bench);

    press();

    assertThat(x()).isEqualTo(0.5D);
  }

  @Test
  void theCooldownStopsASecondStep() {
    learn(1);
    cover(10, "short_grass");
    cover(14, "short_grass");
    press();
    assertThat(bench.ready(step)).isFalse();

    assertThat(press().isCancelled()).isFalse();

    assertThat(x()).isEqualTo(10.5D);
  }

  /** A claim that refuses entering east of {@code x}. */
  private record ClaimEast(double x) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                          @Nullable Id adaptation) {
      return location == null || location.x() <= x;
    }
  }
}
