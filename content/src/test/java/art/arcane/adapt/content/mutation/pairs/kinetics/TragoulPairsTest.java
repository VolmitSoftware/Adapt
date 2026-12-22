package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Tragoul: Grave Smash, Lance Drain and Braced Marrow. */
class TragoulPairsTest {
  private static final Id BONE = Id.minecraft("bone");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "tragoul", SkillTragOul.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void graveSmashDropsABoneGlobe() {
    GraveSmash ability = k.learn(AbilitySlot.FIRST, 1, GraveSmash.class);
    ability.getConfig().globeChanceByLevel = new double[]{1D, 1D, 1D};
    k.holdMace();

    k.smash(k.zombie(1.5D, 0.5D), 4F);

    assertThat(k.bench.world.items()).anyMatch((FakeItemEntity item) -> item.isValid()
        && item.item().type().equals(Id.minecraft("snowball")));
  }

  @Test
  void aHighSmashKillBlastsMobsPastTheNovasEdge() {
    assertThat(blastOnZombieAt(8.5D)).isGreaterThanOrEqualTo(4D);
  }

  @Test
  void aHighSmashKillLeavesMobsInsideTheNovaToTheNova() {
    assertThat(blastOnZombieAt(3.5D)).isZero();
  }

  @Test
  void aHighSmashPostedAfterItsKillStillBlastsMobsPastTheNovasEdge() {
    assertThat(blastOnZombieAt(8.5D, false)).isGreaterThanOrEqualTo(4D);
  }

  private double blastOnZombieAt(double z) {
    return blastOnZombieAt(z, true);
  }

  /**
   * Damage a zombie at (1.5, {@code z}) takes when a level 3 high smash kills a zombie at (1.5, 0.5) beside a level 1
   * Plague Nova, whose nova reaches 5.5 blocks. Paper posts the smash after the hit lands, so after the death.
   */
  private double blastOnZombieAt(double z, boolean smashFirst) {
    GraveSmash ability = k.learn(AbilitySlot.FIRST, 3, GraveSmash.class);
    ability.getConfig().globeChanceByLevel = new double[]{0D, 0D, 0D};
    k.bench.upgrade("tragoul", PlagueNova.class, 1);
    k.holdMace();
    FakeLiving victim = k.zombie(1.5D, 0.5D);
    FakeLiving bystander = k.zombie(1.5D, z);
    double before = bystander.damageTaken();
    if (smashFirst) {
      k.smash(victim, 9F);
    }

    victim.setHealth(0D);
    victim.setDead(true);
    k.bench.adapt.post(new EntityDeathEvent(victim, k.bench.player, k.bench.player, k.bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));
    if (!smashFirst) {
      k.smash(victim, 9F);
    }

    return bystander.damageTaken() - before;
  }

  @ParameterizedTest
  @CsvSource({"1, 0.24, 10.75", "1, 0.30, 11.5", "2, 0.30, 12", "3, 0.30, 13", "3, 0.36, 13"})
  void lanceDrainHealsYouOnARunningHit(int level, double speed, double expectedHealth) {
    k.learn(AbilitySlot.SECOND, level, LanceDrain.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    k.bench.player.setHealth(10D);
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(speed, 0D, 0D)));

    k.bench.kit.hit(k.bench.player, k.zombie(0.5D, 2.5D), 4D, false);

    assertThat(k.bench.player.health()).isCloseTo(expectedHealth, within(1.0E-9D));
  }

  @Test
  void lanceDrainSkipsAMountedHitAsChargeLanceDoes() {
    k.learn(AbilitySlot.SECOND, 1, LanceDrain.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    k.bench.player.setHealth(10D);
    FakeLiving horse = k.bench.world.add(new FakeLiving(Id.minecraft("horse"), k.bench.player.location()));
    horse.addPassenger(k.bench.player);
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.3D, 0D, 0D)));

    k.bench.kit.hit(k.bench.player, k.zombie(0.5D, 2.5D), 4D, false);

    assertThat(k.bench.player.health()).isEqualTo(10D);
  }

  @Test
  void lanceDrainNeedsARun() {
    k.learn(AbilitySlot.SECOND, 1, LanceDrain.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    k.bench.player.setHealth(10D);

    k.bench.kit.hit(k.bench.player, k.zombie(0.5D, 2.5D), 4D, false);

    assertThat(k.bench.player.health()).isEqualTo(10D);
  }

  @Test
  void bracedMarrowGivesTheBoneBackDuringABrace() {
    k.learn(AbilitySlot.THIRD, 1, BracedMarrow.class);
    k.bench.upgrade("tragoul", Deathless.class, 1);
    k.holdMace();
    k.bench.player.inventory().setItem(5, FakeItem.of("bone").copyWithAmount(5));
    k.smash(k.zombie(1.5D, 0.5D), 4F);
    k.quakeBrace();

    k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 12D,
        FinalDamage.IDENTITY));

    assertThat(k.bench.count(BONE)).isEqualTo(5);
  }

  @Test
  void bracedMarrowGivesTheBoneBackWhenDeathlessThenSavesFromTheHit() {
    k.learn(AbilitySlot.THIRD, 1, BracedMarrow.class);
    k.bench.upgrade("tragoul", Deathless.class, 1);
    k.holdMace();
    k.bench.player.inventory().setItem(5, FakeItem.of("bone").copyWithAmount(5));
    k.smash(k.zombie(1.5D, 0.5D), 4F);
    k.quakeBrace();
    k.bench.player.setHealth(2D);

    EntityDamageEvent hit = k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 12D, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isTrue();
    assertThat(k.bench.count(BONE)).isEqualTo(5);
  }

  @Test
  void withoutABraceMarrowArmorSpendsTheBone() {
    k.learn(AbilitySlot.THIRD, 1, BracedMarrow.class);
    k.bench.upgrade("tragoul", Deathless.class, 1);
    k.holdMace();
    k.bench.player.inventory().setItem(5, FakeItem.of("bone").copyWithAmount(5));

    k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 12D,
        FinalDamage.IDENTITY));

    assertThat(k.bench.count(BONE)).isEqualTo(4);
  }
}
