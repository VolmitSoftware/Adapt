package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PlayerVelocityEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BlockingMasteriesTest {
  private static final Id SHIELD = Id.minecraft("shield");
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillBlocking blocking;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Guard", 0.5D, 61D, 0.5D);
    player.inventory().setOffHand(FakeItem.tool("shield", 336));
    adapt = TestAdapt.start(platform, List.of(SkillBlocking.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    blocking = (SkillBlocking) registry.getSkill("blocking");
    PlayerSkillLine line = profile.getData().getSkillLine("blocking");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), blocking)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void blockingDeclaresFourMasteriesOverFourteenAdaptationsAndACapstone() {
    assertThat(blocking.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Armorer.ID, Turnabout.ID, ShieldLine.ID, Shieldsmith.ID);
    assertThat(blocking.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(blocking, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> blocking.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(blocking.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(14);
    assertThat(Masteries.perk(blocking, Masteries.group(blocking, Armorer.ID))).contains("45%");
    assertThat(Masteries.perk(blocking, Masteries.group(blocking, Turnabout.ID))).contains("0.1s");
    assertThat(Masteries.perk(blocking, Masteries.group(blocking, Shieldsmith.ID))).contains("3s");
    assertThat(Masteries.capstoneText(blocking)).contains("4s", "0.5s", "6s");
  }

  @Test
  void armorerCutsTheMountsDamageWhileTheRiderHoldsAShieldUp() {
    buy(Armorer.ID);
    learn(BlockingHorseArmorer.class, 1);
    FakeLiving horse = mount();
    player.setBlocking(true);

    assertThat(hurt(horse, 10D).damage()).isCloseTo(5.5D, within(1.0E-9D));
  }

  @Test
  void aMountTakesFullDamageWithoutArmorer() {
    learn(BlockingHorseArmorer.class, 1);
    FakeLiving horse = mount();
    player.setBlocking(true);

    assertThat(hurt(horse, 10D).damage()).isEqualTo(10D);
  }

  @Test
  void armorerLeavesTheMountAloneWhileTheShieldIsDown() {
    buy(Armorer.ID);
    learn(BlockingHorseArmorer.class, 1);
    FakeLiving horse = mount();

    assertThat(hurt(horse, 10D).damage()).isEqualTo(10D);
  }

  @Test
  void turnaboutParriesAHitThatComesJustAfterThePerfectGuardWindow() throws InterruptedException {
    BlockingPerfectGuard guard = learn(BlockingPerfectGuard.class, 5);
    guard.getConfig().raiseDelayMillis = 0L;
    guard.getConfig().windowMillisBase = 0D;
    guard.getConfig().windowMillisFactor = 0D;
    buy(Turnabout.ID);
    FakeLiving zombie = zombie(2D);

    long raised = System.currentTimeMillis();
    raise();
    Thread.sleep(40L);
    EntityDamageByEntityEvent struck = hit(zombie);
    Assumptions.assumeTrue(System.currentTimeMillis() - raised < 95L);

    assertThat(struck.isCancelled()).isTrue();
  }

  @Test
  void aLateRaiseParriesNothingWithoutTurnabout() throws InterruptedException {
    BlockingPerfectGuard guard = learn(BlockingPerfectGuard.class, 5);
    guard.getConfig().raiseDelayMillis = 0L;
    guard.getConfig().windowMillisBase = 0D;
    guard.getConfig().windowMillisFactor = 0D;
    FakeLiving zombie = zombie(2D);

    raise();
    Thread.sleep(40L);

    assertThat(hit(zombie).isCancelled()).isFalse();
  }

  @Test
  void turnaboutSendsAParriedArrowBackAtTheShooter() {
    learn(BlockingPerfectGuard.class, 5);
    buy(Turnabout.ID);
    FakeLiving skeleton = zombie(8D);
    FakeProjectile arrow = arrow(skeleton);

    raise();
    EntityDamageByEntityEvent shot = shoot(arrow, skeleton);
    platform.scheduler().advance(2);

    assertThat(shot.isCancelled()).isTrue();
    assertThat(arrow.shooter().uuid()).isEqualTo(player.uuid());
    Vec3 toShooter = skeleton.location().position().subtract(player.location().position()).normalize();
    assertThat(arrow.velocity().normalize().dot(toShooter)).isGreaterThan(0.9D);
  }

  @Test
  void turnaboutSendsTheArrowBackAfterTheServerDeflectsTheCancelledHit() {
    learn(BlockingPerfectGuard.class, 5);
    buy(Turnabout.ID);
    FakeLiving skeleton = zombie(8D);
    FakeProjectile arrow = arrow(skeleton);

    raise();
    EntityDamageByEntityEvent shot = shoot(arrow, skeleton);
    // A refused arrow hit is deflected straight after the event: velocity scaled by -0.5 and damped by 0.2.
    arrow.setVelocity(arrow.velocity().multiply(-0.1D));
    platform.scheduler().advance(2);

    assertThat(shot.isCancelled()).isTrue();
    Vec3 toShooter = skeleton.location().position().subtract(player.location().position()).normalize();
    assertThat(arrow.velocity().normalize().dot(toShooter)).isGreaterThan(0.9D);
    assertThat(arrow.velocity().length()).isGreaterThanOrEqualTo(1.5D);
  }

  @Test
  void turnaboutSendsTheArrowBackEvenWithAMasterworkedMirrorBlock() {
    learn(BlockingPerfectGuard.class, 5);
    learn(BlockingCounterGuard.class, 5);
    learn(BlockingMirrorBlock.class, 5);
    buy(Turnabout.ID);
    FakeLiving skeleton = zombie(8D);
    FakeProjectile arrow = arrow(skeleton);

    raise();
    EntityDamageByEntityEvent shot = shoot(arrow, skeleton);
    platform.scheduler().advance(2);

    assertThat(shot.isCancelled()).isTrue();
    assertThat(blocking.riposting(player)).isTrue();
    assertThat(arrow.shooter().uuid()).isEqualTo(player.uuid());
    Vec3 toShooter = skeleton.location().position().subtract(player.location().position()).normalize();
    assertThat(arrow.velocity().normalize().dot(toShooter)).isGreaterThan(0.9D);
  }

  @Test
  void aParriedArrowStaysTheShootersWithoutTurnabout() {
    learn(BlockingPerfectGuard.class, 5);
    FakeLiving skeleton = zombie(8D);
    FakeProjectile arrow = arrow(skeleton);

    raise();
    EntityDamageByEntityEvent shot = shoot(arrow, skeleton);
    platform.scheduler().advance(2);

    assertThat(shot.isCancelled()).isTrue();
    assertThat(arrow.shooter().uuid()).isEqualTo(skeleton.uuid());
  }

  @Test
  void shieldLineBracesASneakWalkWithTheShieldDown() {
    learn(BlockingBastionStance.class, 5);
    buy(ShieldLine.ID);

    assertThat(sneakWalk()).isGreaterThan(0D);
  }

  @Test
  void aSneakWalkWithTheShieldDownIsNoStanceWithoutShieldLine() {
    learn(BlockingBastionStance.class, 5);

    assertThat(sneakWalk()).isEqualTo(0D);
  }

  @Test
  void shieldLineLetsAnAllyBehindTheShieldResistKnockback() {
    learn(BlockingBastionStance.class, 5);
    learn(BlockingShieldWall.class, 5);
    buy(ShieldLine.ID);

    Vec3 pushed = shelteredKnockback();

    assertThat(pushed.x()).isLessThan(1D);
    assertThat(pushed.z()).isLessThan(1D);
    assertThat(pushed.y()).isEqualTo(0.4D);
  }

  @Test
  void anAllyBehindTheShieldTakesFullKnockbackWithoutShieldLine() {
    learn(BlockingBastionStance.class, 5);
    learn(BlockingShieldWall.class, 5);

    assertThat(shelteredKnockback()).isEqualTo(new Vec3(1D, 0.4D, 1D));
  }

  @Test
  void shieldsmithBashesThroughTheShieldCooldownEndsItAndGivesResistance() {
    learn(BlockingBulwarkBash.class, 1);
    buy(Shieldsmith.ID);
    player.setCooldown(SHIELD, 100);

    EntityDamageByEntityEvent bash = bash();

    assertThat(bash.damage()).isGreaterThan(2D);
    assertThat(player.hasCooldown(SHIELD)).isFalse();
    assertThat(player.hasEffect(RESISTANCE)).isTrue();
  }

  @Test
  void aBashGivesNoResistanceAndWaitsOutTheShieldCooldownWithoutShieldsmith() {
    learn(BlockingBulwarkBash.class, 1);
    player.setCooldown(SHIELD, 100);

    EntityDamageByEntityEvent blocked = bash();
    assertThat(blocked.damage()).isEqualTo(2D);
    assertThat(player.hasCooldown(SHIELD)).isTrue();

    player.setCooldown(SHIELD, 0);
    assertThat(bash().damage()).isGreaterThan(2D);
    assertThat(player.hasEffect(RESISTANCE)).isFalse();
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndHoldsTheRiposteOpenLonger() throws InterruptedException {
    assertThat(Masteries.buyCapstone(profile.getData(), blocking)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    configure("masterworkRiposteMillis = 50\ncapstoneRiposteMillis = 60000\n");
    learn(BlockingPerfectGuard.class, 5);
    FakeLiving zombie = zombie(2D);
    raise();
    hit(zombie);
    Thread.sleep(150L);
    assertThat(blocking.riposting(player)).isFalse();

    capstone();
    raise();
    hit(zombie);
    Thread.sleep(150L);

    assertThat(blocking.riposting(player)).isTrue();
  }

  @Test
  void withTheCapstoneACounterKeepsTheRiposteOpenLonger() throws InterruptedException {
    configure("capstoneRiposteMillis = 200\ncapstoneRiposteStepMillis = 60000\ncapstoneRiposteMaxMillis = 60000\n");
    capstone();
    learn(BlockingPerfectGuard.class, 5);
    learn(BlockingCounterGuard.class, 1);

    raise();
    hit(zombie(2D));
    platform.scheduler().advance(2);
    Thread.sleep(350L);

    assertThat(blocking.riposting(player)).isTrue();
  }

  @Test
  void aCounterKeepsNoRiposteOpenLongerWithoutTheCapstone() throws InterruptedException {
    configure("masterworkRiposteMillis = 200\ncapstoneRiposteStepMillis = 60000\ncapstoneRiposteMaxMillis = 60000\n");
    learn(BlockingPerfectGuard.class, 5);
    learn(BlockingCounterGuard.class, 1);

    raise();
    hit(zombie(2D));
    platform.scheduler().advance(2);
    Thread.sleep(350L);

    assertThat(blocking.riposting(player)).isFalse();
  }

  @Test
  void withTheCapstoneARiposteWithoutCountersEndsOnTime() throws InterruptedException {
    configure("capstoneRiposteMillis = 200\ncapstoneRiposteStepMillis = 60000\ncapstoneRiposteMaxMillis = 60000\n");
    capstone();
    learn(BlockingPerfectGuard.class, 5);

    raise();
    hit(zombie(2D));
    platform.scheduler().advance(2);
    Thread.sleep(350L);

    assertThat(blocking.riposting(player)).isFalse();
  }

  @Test
  void countersStretchTheCapstoneRiposteNoFurtherThanItsLongest() throws InterruptedException {
    configure("capstoneRiposteMillis = 200\ncapstoneRiposteStepMillis = 60000\ncapstoneRiposteMaxMillis = 250\n");
    capstone();
    learn(BlockingPerfectGuard.class, 5);
    learn(BlockingCounterGuard.class, 1);

    raise();
    hit(zombie(2D));
    platform.scheduler().advance(2);
    Thread.sleep(350L);

    assertThat(blocking.riposting(player)).isFalse();
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), blocking, Masteries.group(blocking, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(Armorer.ID);
    buy(Turnabout.ID);
    buy(ShieldLine.ID);
    buy(Shieldsmith.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), blocking)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void configure(String raw) {
    assertThat(ComponentHost.of(blocking).reloadConfigSnapshot(raw, data.resolve("blocking.toml").toFile(), false)).isTrue();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = blocking.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("blocking").setAdaptation(adaptation, level);
    return adaptation;
  }

  private FakeLiving zombie(double ahead) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), player.location().add(player.location().direction().multiply(ahead)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return world.add(zombie);
  }

  private FakeLiving mount() {
    FakeLiving horse = world.add(new FakeLiving(Id.minecraft("horse"), new Loc(world, 0.5D, 61D, 0.5D)));
    horse.addPassenger(player);
    return horse;
  }

  private FakeProjectile arrow(FakeLiving shooter) {
    Vec3 ahead = player.location().direction();
    FakeProjectile arrow = world.add(new FakeProjectile(Id.minecraft("arrow"), player.location().add(ahead.multiply(1.5D)).add(0D, 1.5D, 0D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(ahead.multiply(-2D));
    return arrow;
  }

  private EntityDamageEvent hurt(FakeLiving mount, double damage) {
    return adapt.post(new EntityDamageEvent(mount, DamageCause.FALL, Id.minecraft("fall"), damage, FinalDamage.IDENTITY));
  }

  private void raise() {
    player.setHandRaised(true);
    player.setActiveItem(player.inventory().offHand());
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, player.inventory().offHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private EntityDamageByEntityEvent hit(FakeLiving attacker) {
    return adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }

  private EntityDamageByEntityEvent shoot(FakeProjectile arrow, FakeLiving shooter) {
    return adapt.post(new EntityDamageByEntityEvent(player, arrow, shooter, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D,
        false, FinalDamage.IDENTITY));
  }

  private double sneakWalk() {
    double base = player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0.2D, 0D, 0D)));
    platform.scheduler().advance(3);
    return player.attributeValue(Attributes.KNOCKBACK_RESISTANCE) - base;
  }

  private Vec3 shelteredKnockback() {
    Vec3 ahead = player.location().direction();
    Loc behind = player.location().add(ahead.multiply(-2D));
    FakePlayer ally = platform.player("Ally", behind.x(), behind.y(), behind.z());
    adapt.join(ally);
    player.setBlocking(true);
    FakeLiving zombie = zombie(4D);

    adapt.post(new EntityDamageByEntityEvent(ally, zombie, zombie, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D,
        false, FinalDamage.IDENTITY));
    return adapt.post(new PlayerVelocityEvent(ally, new Vec3(1D, 0.4D, 1D))).velocity();
  }

  private EntityDamageByEntityEvent bash() {
    player.holding(FakeItem.tool("iron_sword", 250));
    player.setSprinting(true);
    player.setOnGround(false);
    player.setFallDistance(1F);
    return adapt.post(new EntityDamageByEntityEvent(zombie(1.5D), player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));
  }
}
