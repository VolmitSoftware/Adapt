package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Kinetics, third ability: Joust strikes every creature a fast spear charge passes. */
class JoustTest {
  private static final double ATTACK = 6D;
  private static final double SPEED = 0.3D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Lancer lancer;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillKinetics.class));
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, ATTACK);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("enchanting", "kinetics", AbilitySlot.THIRD, level);
    assertThat(bench.handler("enchanting", "kinetics", AbilitySlot.THIRD, Joust.class)).isNotNull();
    bench.upgrade("kinetics", Lancer.class, 1);
    lancer = PairAbility.owned(Lancer.ID, Lancer.class);
    FakeItem spear = FakeItem.tool("iron_spear", 250).enchant("sharpness", 2);
    bench.player.holding(lancer.isLance(spear) ? spear : FakeItem.tool("trident", 250).enchant("sharpness", 2));
  }

  private TestMob mob(double x, double zed) {
    return TestMob.spawn(bench.platform, "zombie", x, zed);
  }

  /** Runs forward {@code blocks} in a tick at charging speed, the move event Lancer and Joust read. */
  private void run(double blocks) {
    Loc from = bench.player.location();
    Loc to = from.add(0D, 0D, blocks);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
    bench.advance(1);
  }

  /** Charges at speed and spears {@code first}. */
  private void charge(TestMob first) {
    run(SPEED);
    lancer.chargeAtCap(bench.player);
    bench.kit.hit(bench.player, first, ATTACK, false);
  }

  /** The line of {@code count} zombies one block apart from z 3 on, in the lane the player runs down. */
  private List<TestMob> line(int count) {
    List<TestMob> mobs = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      mobs.add(mob(0.3D, 3D + i));
    }
    return mobs;
  }

  private void ride(int blocks) {
    for (int i = 0; i < blocks; i++) {
      run(SPEED);
    }
  }

  @Test
  void aChargedHitOpensAJoustThatStrikesEachCreatureThePlayerPasses() {
    learn(1);
    TestMob first = mob(0.3D, 1.5D);
    List<TestMob> pack = line(2);

    charge(first);
    ride(14);

    for (TestMob mob : pack) {
      assertThat(mob.damageTaken()).isGreaterThan(0D);
    }
  }

  @Test
  void aSlowHitOpensNoJoust() {
    learn(1);
    TestMob first = mob(0.3D, 1.5D);
    TestMob ahead = mob(0.3D, 3D);

    bench.kit.hit(bench.player, first, ATTACK, false);
    ride(14);

    assertThat(ahead.damageTaken()).isZero();
  }

  @Test
  void aGallopEarnsTheSpeedBonus() {
    learn(1);
    TestMob horse = mob(0.5D, 0.5D);
    horse.addPassenger(bench.player);
    for (int tick = 0; tick < 4; tick++) {
      Loc from = horse.location();
      horse.moveTo(from.add(0D, 0D, SPEED));
      bench.adapt.post(new PlayerMoveEvent(bench.player, from, horse.location()));
      bench.advance(1);
    }

    assertThat(lancer.speedBonusActive(bench.player)).isTrue();
  }

  @Test
  void eachCreatureIsStruckOnceAtTheSharePlusTheSpearEnchantments() {
    learn(1);
    TestMob first = mob(0.3D, 1.5D);
    TestMob pass = mob(0.3D, 3D);

    charge(first);
    ride(14);

    double one = pass.damageTaken();
    assertThat(one).isGreaterThan(0.6D * ATTACK);
    ride(10);
    assertThat(pass.damageTaken()).isCloseTo(one, within(1.0E-9D));
  }

  @Test
  void theFirstCreatureTakesNoExtraHitAndLevelsScaleTheShare() {
    learn(1);
    TestMob first = mob(0.3D, 1.5D);
    TestMob low = mob(0.3D, 3D);
    charge(first);
    ride(14);
    double atOne = low.damageTaken();
    assertThat(first.damageTaken()).isZero();
    stop();
    start();
    learn(3);
    TestMob again = mob(0.3D, 1.5D);
    TestMob high = mob(0.3D, 3D);
    charge(again);
    ride(14);

    assertThat(high.damageTaken()).isGreaterThan(atOne);
  }

  @Test
  void theTargetCountComesFromTheLevel() {
    assertThat(struckOfTen(1)).isEqualTo(3);
    stop();
    start();
    assertThat(struckOfTen(2)).isEqualTo(5);
    stop();
    start();
    assertThat(struckOfTen(3)).isEqualTo(7);
  }

  private int struckOfTen(int level) {
    learn(level);
    TestMob first = mob(0.3D, 1.5D);
    List<TestMob> pack = line(10);
    charge(first);
    ride(30);
    return (int) pack.stream().filter((TestMob mob) -> mob.damageTaken() > 0D).count();
  }

  @Test
  void slowingDownEndsTheJoust() {
    learn(3);
    TestMob first = mob(0.3D, 1.5D);
    TestMob ahead = mob(0.3D, 4D);
    charge(first);
    bench.advance(3);
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, from.add(0D, 0D, 0.01D)));
    bench.advance(2);

    ride(14);

    assertThat(ahead.damageTaken()).isZero();
  }

  @Test
  void takingDamageEndsTheJoust() {
    learn(3);
    TestMob first = mob(0.3D, 1.5D);
    TestMob ahead = mob(0.3D, 4D);
    charge(first);
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 2D,
        FinalDamage.IDENTITY));

    ride(14);

    assertThat(ahead.damageTaken()).isZero();
  }

  @Test
  void playersTakeLessThanMobsAndAtMostThreePerJoust() {
    learn(3);
    TestMob first = mob(0.3D, 1.5D);
    TestMob twin = mob(0.7D, 3D);
    List<FakePlayer> rivals = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      rivals.add(bench.platform.player("Rival" + i, 0.3D, SignatureBench.Y, 3D + i));
    }
    charge(first);
    ride(20);

    long struck = rivals.stream().filter((FakePlayer rival) -> rival.health() < 20D).count();
    assertThat(struck).isEqualTo(3L);
    assertThat(20D - rivals.get(0).health()).isGreaterThan(0D).isLessThan(twin.damageTaken() * 0.75D);
  }
}
