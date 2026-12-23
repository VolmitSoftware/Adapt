package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityLungeEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KineticsMasteriesTest {
  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> kinetics;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Lancer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    kinetics = registry.getSkill("kinetics");
    PlayerSkillLine line = profile.getData().getSkillLine("kinetics");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), kinetics)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void kineticsDeclaresThreeMasteriesOverThirteenAdaptationsAndACapstone() {
    assertThat(kinetics.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Skyfall.ID, Pikeman.ID, Charger.ID);
    assertThat(kinetics.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(kinetics, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> kinetics.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(kinetics.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(13);
    assertThat(Masteries.perk(kinetics, Masteries.group(kinetics, Skyfall.ID))).contains("3 times");
    assertThat(Masteries.perk(kinetics, Masteries.group(kinetics, Pikeman.ID))).contains("2.5s");
    assertThat(Masteries.capstoneText(kinetics)).contains("4s", "Falling");
  }

  @Test
  void skyfallKeepsTheFallHeightOfASmashDuringTheBounce() {
    learn(KineticsReboundAnvil.class, 1);
    buy(Skyfall.ID);
    FakeLiving target = creeper(1.5D, 0.5D);
    player.setOnGround(false);
    smash(target, 12F);

    smash(target, 9F);

    assertThat(player.fallDistance()).isEqualTo(9F);
  }

  @Test
  void aSmashDuringTheBounceLosesItsFallHeightWithoutSkyfall() {
    learn(KineticsReboundAnvil.class, 1);
    FakeLiving target = creeper(1.5D, 0.5D);
    player.setOnGround(false);
    smash(target, 12F);

    smash(target, 9F);

    assertThat(player.fallDistance()).isZero();
  }

  @Test
  void skyfallKeepsTheFallHeightOfThreeSmashesInARowOnly() {
    learn(KineticsReboundAnvil.class, 1);
    buy(Skyfall.ID);
    FakeLiving target = creeper(1.5D, 0.5D);
    player.setOnGround(false);
    smash(target, 12F);
    for (int i = 0; i < 3; i++) {
      smash(target, 9F);
      assertThat(player.fallDistance()).isEqualTo(9F);
    }

    smash(target, 9F);

    assertThat(player.fallDistance()).isZero();
  }

  @Test
  void pikemanShovesAPinnedEnemyInsideTheDeadZoneEveryInterval() {
    spearman();
    buy(Pikeman.ID);
    FakeLiving target = pinned();

    target.moveTo(new Loc(world, 1.5D, 61D, 0.5D));
    platform.scheduler().advance(5);
    assertThat(target.velocity().x()).isGreaterThan(0D);

    target.setVelocity(Vec3.ZERO);
    platform.scheduler().advance(25);
    assertThat(target.velocity().x()).isZero();

    platform.scheduler().advance(25);
    assertThat(target.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void aPinnedEnemyInsideTheDeadZoneIsLeftAloneWithoutPikeman() {
    spearman();
    FakeLiving target = pinned();

    target.moveTo(new Loc(world, 1.5D, 61D, 0.5D));
    platform.scheduler().advance(60);

    assertThat(target.velocity().x()).isZero();
  }

  @Test
  void chargerScoresAHitAfterALungeAtTheDashSpeed() {
    lancer();
    buy(Charger.ID);
    lunge();

    assertThat(hit(creeper(2.5D, 0.5D), 10D).damage()).isGreaterThan(10D);
  }

  @Test
  void aHitAfterALungeGetsNoSpeedDamageWithoutCharger() {
    lancer();
    lunge();

    assertThat(hit(creeper(2.5D, 0.5D), 10D).damage()).isEqualTo(10D);
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndLetsFallingStoreMomentum() {
    assertThat(Masteries.buyCapstone(profile.getData(), kinetics)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    fall();
    assertThat(momentum()).isZero();

    capstone();
    fall();

    assertThat(momentum()).isGreaterThan(0D);
  }

  @Test
  void theCapstoneFadesMomentumAfterStandingStillForItsTime() {
    capstone();
    run();
    assertThat(momentum()).isGreaterThan(0D);

    platform.scheduler().advance(79);
    assertThat(momentum()).isGreaterThan(0D);

    platform.scheduler().advance(1);
    assertThat(momentum()).isZero();
  }

  @Test
  void momentumStaysThroughAPauseWithoutTheCapstone() {
    run();

    platform.scheduler().advance(200);

    assertThat(momentum()).isGreaterThan(0D);
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), kinetics, Masteries.group(kinetics, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(Skyfall.ID);
    buy(Pikeman.ID);
    buy(Charger.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), kinetics)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = kinetics.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("kinetics").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void spearman() {
    player.holding(FakeItem.tool("iron_spear", 250));
    learn(KineticsImpalePin.class, 5);
    learn(KineticsDeadZone.class, 1);
  }

  private void lancer() {
    player.holding(FakeItem.tool("iron_spear", 250));
    learn(KineticsLungeConductor.class, 1);
    learn(KineticsChargeLance.class, 1);
  }

  private FakeLiving pinned() {
    FakeLiving target = creeper(5.0D, 0.5D);
    hit(target, 2D);
    assertThat(target.effects()).isNotEmpty();
    target.setVelocity(Vec3.ZERO);
    return target;
  }

  private void lunge() {
    adapt.post(new EntityLungeEvent(player, 1));
    player.setVelocity(new Vec3(1.0D, 0D, 0D));
    platform.scheduler().advance(1);
  }

  /** A smash landing with {@code height} fallen, then vanilla's reset of the fall distance and the next move. */
  private void smash(FakeLiving target, float height) {
    player.holding(FakeItem.tool("mace", 500));
    player.setFallDistance(height);
    adapt.post(new EntityAttemptSmashAttackEvent(player, target, player.inventory().mainHand(), true, UseResult.DEFAULT));
    player.setFallDistance(0F);
    Loc at = player.location();
    adapt.post(new PlayerMoveEvent(player, at, at.add(0D, -0.1D, 0D)));
    adapt.post(new PlayerMoveEvent(player, at, at.add(0D, 0.01D, 0D)));
    player.setFallDistance(0F);
    adapt.post(new PlayerMoveEvent(player, at, at.add(0D, -0.1D, 0D)));
  }

  @Test
  void theHeightSkyfallKeptEndsOnTheGround() {
    learn(KineticsReboundAnvil.class, 1);
    buy(Skyfall.ID);
    FakeLiving target = creeper(1.5D, 0.5D);
    player.setOnGround(false);
    smash(target, 12F);
    smash(target, 9F);

    player.setOnGround(true);
    fallStep();
    player.setOnGround(false);
    player.setFallDistance(0F);
    fallStep();

    assertThat(player.fallDistance()).isZero();
  }

  private void fallStep() {
    Loc at = player.location();
    adapt.post(new PlayerMoveEvent(player, at, at.add(0D, -0.1D, 0D)));
  }

  private void fall() {
    player.setOnGround(false);
    player.setMovement(new Vec3(0D, -1D, 0D));
    Loc at = player.location();
    adapt.post(new PlayerMoveEvent(player, at, at.add(0D, -1D, 0D)));
  }

  private void run() {
    player.setMovement(new Vec3(0.6D, 0D, 0D));
    Loc at = player.location();
    adapt.post(new PlayerMoveEvent(player, at, at.add(0.6D, 0D, 0D)));
  }

  private double momentum() {
    return ((SkillKinetics) kinetics).momentum(player);
  }

  private FakeLiving creeper(double x, double z) {
    FakeLiving creeper = world.add(new FakeLiving(Id.minecraft("creeper"), new Loc(world, x, 61D, z)));
    creeper.trait(EntityTrait.MONSTER);
    creeper.trait(EntityTrait.ENEMY);
    return creeper;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
