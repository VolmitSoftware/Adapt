package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Agility, third ability: Hit and Run pays moves back for every creature a harmful brew hits. */
class HitAndRunTest {
  private static final double GROUND = SignatureBench.Y;
  private static final Id ROLL_COOLDOWN = Id.minecraft("hay_block");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAgility.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    AdaptPorts.uninstall(MotionPort.class);
  }

  /** Hit and Run at {@code level} with Blast Vault at level 1 beside it. */
  private void hitAndRun(int level) {
    bench.ability("brewing", "agility", AbilitySlot.THIRD, level);
    bench.kit.learn("brewing", "agility", AbilitySlot.SECOND, 1);
  }

  private int skyrunner() {
    return bench.upgrade("agility", Skyrunner.class, 1).getMidAirCharges(1);
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, GROUND, 3.5D);
    zombie.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.25D);
    return zombie;
  }

  private ItemRef poison() {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison");
  }

  /** A standing throw of {@code potion} that breaks three blocks ahead and reaches {@code hit}. */
  private PotionSplashEvent splash(ItemRef potion, LivingRef... hit) {
    bench.player.setSprinting(false);
    return BrewTestKit.splash(bench, potion, bench.player.location().add(0D, 0D, 3D), hit);
  }

  /** A sprinting throw at the player's feet that Blast Vault takes, reaching {@code hit}. */
  private void vault(ItemRef potion, LivingRef... hit) {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    bench.player.moveTo(bench.player.location().withRotation(0F, 70F));
    FakeProjectile thrown = new FakeProjectile(potion.type(), bench.player.eyeLocation());
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    bench.world.add(thrown);
    bench.adapt.post(new ProjectileLaunchEvent(thrown));
    thrown.moveTo(bench.player.location());
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    for (LivingRef living : hit) {
      affected.put(living, 1D);
    }
    bench.adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), affected));
    bench.player.setVelocity(Vec3.ZERO);
  }

  private void sprintJump() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    step();
    bench.player.setOnGround(false);
    step();
  }

  private void step() {
    Loc from = bench.player.location();
    Loc to = from.add(0D, 0D, 0.2D);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  private int spendAll() {
    int spent = 0;
    while (spent < 20 && AgilityDash.spendAirCharge(bench.player)) {
      spent++;
    }
    return spent;
  }

  @Test
  void theFirstHitResetsBlastVaultsCooldown() {
    hitAndRun(1);
    vault(poison());
    assertThat(BlastVault.coolingDown(bench.player)).isTrue();
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.HIT_AND_RUN);

    splash(poison(), zombie(0.5D));

    assertThat(BlastVault.coolingDown(bench.player)).isFalse();
    assertThat(cues).hasSize(1);
  }

  @Test
  void aBlastVaultSplashDoesNotResetBlastVaultButStillSlows() {
    hitAndRun(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, GROUND, -1.5D);
    zombie.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.25D);

    vault(poison(), zombie);

    assertThat(BlastVault.coolingDown(bench.player)).isTrue();
    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.25D * 0.7D, within(1.0E-9D));
  }

  @Test
  void eachHitAddsOneAirDashChargeUpToTheLevelCap() {
    hitAndRun(2);
    int full = skyrunner();
    sprintJump();

    splash(poison(), zombie(-1.5D), zombie(0.5D), zombie(2.5D));

    assertThat(spendAll()).isEqualTo(full + 2);
  }

  @Test
  void chargesGivenOnTheGroundCarryIntoTheNextJump() {
    hitAndRun(1);
    int full = skyrunner();
    bench.player.setOnGround(true);
    step();

    splash(poison(), zombie(0.5D));
    sprintJump();

    assertThat(spendAll()).isEqualTo(full + 1);
  }

  @Test
  void aSplashAfterAWorldChangePaysTheNextTakeOff() {
    hitAndRun(1);
    int full = skyrunner();
    bench.player.setOnGround(true);
    step();
    splash(poison(), zombie(0.5D));

    bench.adapt.post(new PlayerChangedWorldEvent(bench.player, bench.world));
    splash(poison(), zombie(1.5D));
    sprintJump();

    assertThat(spendAll()).isEqualTo(full + 1);
  }

  @Test
  void aSplashAfterDeathPaysTheNextTakeOff() {
    hitAndRun(1);
    int full = skyrunner();
    bench.player.setOnGround(true);
    step();
    splash(poison(), zombie(0.5D));

    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.FALL, new ArrayList<>(), 0,
        false, false, 0, 0, 0));
    splash(poison(), zombie(1.5D));
    sprintJump();

    assertThat(spendAll()).isEqualTo(full + 1);
  }

  @Test
  void chargesThatExpireMidAirDoNotComeBackOnTheNextTakeOff() {
    hitAndRun(1);
    int full = skyrunner();
    sprintJump();
    splash(poison(), zombie(0.5D));
    step();

    bench.advance(161);
    sprintJump();

    assertThat(spendAll()).isEqualTo(full);
  }

  @Test
  void chargesGivenMidAirComeOnceAndOnceMoreOnTheNextTakeOff() {
    hitAndRun(1);
    int full = skyrunner();
    sprintJump();
    splash(poison(), zombie(0.5D));
    step();
    step();
    assertThat(spendAll()).isEqualTo(full + 1);

    sprintJump();
    splash(poison(), zombie(1.5D));
    step();

    assertThat(spendAll()).isEqualTo(full + 1);
  }

  @Test
  void chargesAnotherAbilityBankedComeOnTopOfTheExtraOnes() {
    hitAndRun(1);
    Skyrunner sky = bench.upgrade("agility", Skyrunner.class, 1);
    bench.player.setOnGround(true);
    step();
    sky.bonusCharges(bench.player, 2, System.currentTimeMillis() + 60_000L);

    splash(poison(), zombie(0.5D));
    sprintJump();

    assertThat(spendAll()).isEqualTo(sky.getMidAirCharges(1) + 3);
  }

  @Test
  void whereKernelsRunTheExtraChargeReachesThePredictedMovesAtEveryTakeOff() {
    AdaptPorts.install(MotionPort.class, new Kernels());
    hitAndRun(1);
    int full = skyrunner();
    MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_SKYRUNNER);
    bench.player.setOnGround(true);
    step();
    splash(poison(), zombie(0.5D));
    bench.adapt.post(new PlayerChangedWorldEvent(bench.player, bench.world));
    // A world change drops every grant until the next pulse.
    kernel.sync(bench.player, Id.adapt("test/grant"), MotionTuning.ofLevel(1));

    for (int jump = 0; jump < 2; jump++) {
      sprintJump();
      assertThat(kernel.state(bench.player).charges()).isEqualTo(full + 1);
    }

    bench.advance(161);
    assertThat(kernel.state(bench.player).charges()).isEqualTo(full);
    sprintJump();
    assertThat(kernel.state(bench.player).charges()).isEqualTo(full);
  }

  @Test
  void whereKernelsRunAWallLatchLeavesTheExtraChargeAlone() {
    Kernels kernels = new Kernels();
    AdaptPorts.install(MotionPort.class, kernels);
    hitAndRun(1);
    int full = skyrunner();
    MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_SKYRUNNER);
    kernel.sync(bench.player, Id.adapt("test/grant"), MotionTuning.ofLevel(1));
    sprintJump();
    splash(poison(), zombie(0.5D));

    kernels.act(bench.player, AgilityMotionIds.CUE_WALL_LATCH);

    assertThat(spendAll()).isEqualTo(full + 1);
  }

  @Test
  void theExtraChargesEndWithYourDeath() {
    hitAndRun(1);
    int full = skyrunner();
    bench.player.setOnGround(true);
    step();
    splash(poison(), zombie(0.5D));

    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.FALL, new ArrayList<>(), 0,
        false, false, 0, 0, 0));
    sprintJump();

    assertThat(spendAll()).isEqualTo(full);
  }

  @Test
  void extraChargesExpireAfterEightSeconds() {
    hitAndRun(3);
    int full = skyrunner();
    sprintJump();
    splash(poison(), zombie(0.5D));

    bench.advance(161);

    assertThat(spendAll()).isEqualTo(full);
  }

  @Test
  void recharingAgilityMovesFinishAtOnce() {
    hitAndRun(1);
    bench.player.setCooldown(ROLL_COOLDOWN, 200);

    splash(poison(), zombie(0.5D));

    assertThat(bench.player.hasCooldown(ROLL_COOLDOWN)).isFalse();
  }

  @Test
  void aSplashThatHitsNothingRefundsNothing() {
    hitAndRun(3);
    vault(poison());
    bench.player.setCooldown(ROLL_COOLDOWN, 200);

    splash(poison());

    assertThat(BlastVault.coolingDown(bench.player)).isTrue();
    assertThat(bench.player.hasCooldown(ROLL_COOLDOWN)).isTrue();
  }

  @Test
  void aHelpfulSplashRefundsNothing() {
    hitAndRun(3);
    vault(poison());

    splash(BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "swiftness"), zombie(0.5D));

    assertThat(BlastVault.coolingDown(bench.player)).isTrue();
  }

  @Test
  void mobsAreSlowedByTheLevelShareAndPlayersAreNot() {
    hitAndRun(3);
    FakeLiving zombie = zombie(0.5D);
    FakePlayer rival = bench.platform.player("Rival", 1.5D, GROUND, 3.5D);
    double rivalSpeed = rival.attributeValue(Attributes.MOVEMENT_SPEED);

    splash(poison(), zombie, rival);

    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.25D * 0.5D, within(1.0E-9D));
    assertThat(rival.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(rivalSpeed);
    bench.advance(61);
    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.25D, within(1.0E-9D));
  }

  @Test
  void protectedCreaturesDoNotCount() {
    hitAndRun(3);
    vault(poison());
    FakeLiving wolf = BrewTestKit.pet(bench, 0.5D);
    FakePlayer rival = bench.platform.player("Rival", 1.5D, GROUND, 3.5D);

    BrewTestKit.withoutPvp(() -> splash(poison(), wolf, rival));

    assertThat(BlastVault.coolingDown(bench.player)).isTrue();
  }

  @Test
  void aLingeringCloudPaysOncePerCreature() {
    hitAndRun(1);
    FakeLiving zombie = zombie(0.5D);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), zombie.location()));
    Brews.stampCloud(cloud, bench.player.uuid());
    bench.player.setCooldown(ROLL_COOLDOWN, 200);
    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft("poison"), List.of(), List.of(zombie)));
    assertThat(bench.player.hasCooldown(ROLL_COOLDOWN)).isFalse();
    vault(poison());

    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft("poison"), List.of(), List.of(zombie)));

    assertThat(BlastVault.coolingDown(bench.player)).isTrue();
  }

  /** Keeps the charges each kernel is sent and lets a test play a Skyrunner cue. */
  private static final class Kernels implements MotionPort {
    private final Map<Id, Integer> charged = new HashMap<>();
    private final List<MotionListener> skyrunner = new ArrayList<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public MotionState state(PlayerRef player, Id kernel) {
      return MotionState.IDLE.withCharges(charged.getOrDefault(kernel, 0));
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks) {
      charged.put(kernel, charges);
    }

    @Override
    public Subscription onAct(Id kernel, MotionListener listener) {
      if (kernel.equals(AgilityMotionIds.KERNEL_SKYRUNNER)) {
        skyrunner.add(listener);
      }
      return () -> skyrunner.remove(listener);
    }

    void act(PlayerRef player, Id cue) {
      MotionResult result = MotionResult.act(state(player, AgilityMotionIds.KERNEL_SKYRUNNER), Vec3.ZERO)
          .withCue(new FxCue(cue, FxArgs.builder().build()));
      for (MotionListener listener : List.copyOf(skyrunner)) {
        listener.acted(player, result);
      }
    }
  }
}
