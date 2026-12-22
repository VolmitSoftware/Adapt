package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Golemancy, third ability: Rune Link moves part of each mob hit onto an inscribed Guardian golem. */
class RuneLinkTest {
  private static final double EPSILON = 1.0E-9D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private GolemRig golems;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillGolemancy.class));
    golems = new GolemRig(bench);
    bench.player.setLevel(30);
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  @Test
  void aMobHitMovesAQuarterOfItToTheGuardGolemAtTheFirstLevel() {
    learn(1);
    TestMob guard = inscribedGuard(2D);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);

    double taken = Moves.hit(bench, zombie, bench.player, 10D).damage();

    assertThat(taken).isCloseTo(7.5D, within(EPSILON));
    assertThat(guard.health()).isCloseTo(17.5D, within(EPSILON));
  }

  @Test
  void aHigherLevelMovesMore() {
    learn(3);
    TestMob guard = inscribedGuard(2D);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);

    double taken = Moves.hit(bench, zombie, bench.player, 10D).damage();

    assertThat(taken).isCloseTo(5.5D, within(EPSILON));
    assertThat(guard.health()).isCloseTo(15.5D, within(EPSILON));
  }

  @Test
  void playerDamageAndNonHitDamageNeverMove() {
    learn(3);
    TestMob guard = inscribedGuard(2D);
    FakePlayer rival = bench.platform.player("Rival", 4D, 61D, 0D);

    double pvp = Moves.hit(bench, rival, bench.player, 10D).damage();
    double fall = Moves.hurt(bench, bench.player, DamageCause.FALL, "fall", 10D).damage();

    assertThat(pvp).isEqualTo(10D);
    assertThat(fall).isEqualTo(10D);
    assertThat(guard.health()).isEqualTo(20D);
  }

  @Test
  void theGolemNeverDropsBelowAFifthOfItsHealthFromTheLink() {
    learn(3);
    TestMob guard = inscribedGuard(2D);
    guard.setHealth(6D);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);

    double first = Moves.hit(bench, zombie, bench.player, 10D).damage();
    double second = Moves.hit(bench, zombie, bench.player, 10D).damage();

    assertThat(guard.health()).isCloseTo(4D, within(EPSILON));
    assertThat(first).isCloseTo(8D, within(EPSILON));
    assertThat(second).isEqualTo(10D);
  }

  @Test
  void aSharpnessInscriptionReturnsDamageToTheAttacker() {
    learn(3);
    TestMob guard = inscribedGuard(2D);
    inscribe(guard, "sharpness", 3);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);

    Moves.hit(bench, zombie, bench.player, 10D);

    assertThat(zombie.health()).isCloseTo(17D, within(EPSILON));
  }

  @Test
  void aThornsToolInscriptionReturnsItOnceNotTwice() {
    learn(3);
    TestMob guard = inscribedGuard(2D);
    bench.kit.learn("enchanting", "golemancy", AbilitySlot.SECOND, 3);
    use(guard, Moves.book("thorns", 2));
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);

    Moves.hit(bench, zombie, bench.player, 10D);

    assertThat(zombie.health()).isCloseTo(18D, within(EPSILON));
  }

  @Test
  void halfOfTheGolemsProtectionCutAlsoShieldsYou() {
    learn(1);
    TestMob guard = inscribedGuard(2D);
    inscribe(guard, "protection", 4);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);

    double taken = Moves.hit(bench, zombie, bench.player, 10D).damage();

    assertThat(taken).isCloseTo(10D * (1D - 0.08D) * 0.75D, within(EPSILON));
  }

  @Test
  void onlyAnInscribedGuardianGolemDefendingYouWithinEightBlocksLinks() {
    learn(3);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);
    TestMob plain = golems.golem("iron_golem", GolemBody.IRON, 2D, GolemCoreType.GUARDIAN);
    assertThat(Moves.hit(bench, zombie, bench.player, 10D).damage()).isEqualTo(10D);

    TestMob breaker = inscribed(golems.golem("iron_golem", GolemBody.IRON, 3D, GolemCoreType.BREAKER));
    assertThat(Moves.hit(bench, zombie, bench.player, 10D).damage()).isEqualTo(10D);

    TestMob staying = inscribed(golems.golem("iron_golem", GolemBody.IRON, 3D, GolemCoreType.GUARDIAN));
    golems.mode(staying, GolemMode.STAY);
    assertThat(Moves.hit(bench, zombie, bench.player, 10D).damage()).isEqualTo(10D);

    TestMob distant = inscribedGuard(12D);
    assertThat(Moves.hit(bench, zombie, bench.player, 10D).damage()).isEqualTo(10D);
    assertThat(plain.health() + breaker.health() + staying.health() + distant.health()).isEqualTo(80D);
  }

  private void learn(int level) {
    bench.ability("enchanting", "golemancy", AbilitySlot.THIRD, level);
    bench.kit.learn("enchanting", "golemancy", AbilitySlot.FIRST, 3);
    assertThat(bench.handler("enchanting", "golemancy", AbilitySlot.THIRD, RuneLink.class)).isNotNull();
  }

  private TestMob inscribedGuard(double x) {
    return inscribed(golems.golem("iron_golem", GolemBody.IRON, x, GolemCoreType.GUARDIAN));
  }

  private TestMob inscribed(TestMob golem) {
    inscribe(golem, "efficiency", 1);
    return golem;
  }

  private void inscribe(TestMob golem, String enchant, int level) {
    use(golem, Moves.book(enchant, level));
    assertThat(GolemInscription.carries(golem)).isTrue();
  }

  private void use(TestMob target, ItemRef book) {
    bench.player.inventory().setMainHand(book);
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, target, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }
}
