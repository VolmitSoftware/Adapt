package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Agility, second ability: Updraft Edge sharpens airborne hits and refunds charges on air kills. */
class UpdraftEdgeTest {
  private static final double SWING = 5D;
  private static final double SHARPNESS_TWO = 1.5D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner skyrunner;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAirborneHitAddsHalfTheSharpnessBonusAtTheFirstLevel() {
    learn(1, 1);
    sharpSword();
    AgilityRig.airborne(bench, 6);

    assertThat(swing(zombie()).damage()).isCloseTo(SWING + 0.5D * SHARPNESS_TWO, within(1.0E-9D));
  }

  @Test
  void theTopLevelAddsTheWholeBonus() {
    learn(3, 1);
    sharpSword();
    AgilityRig.airborne(bench, 6);

    assertThat(swing(zombie()).damage()).isCloseTo(SWING + SHARPNESS_TWO, within(1.0E-9D));
  }

  @Test
  void aGroundedOrJustJumpedHitGetsNoBonus() {
    learn(3, 1);
    sharpSword();
    bench.player.setOnGround(true);
    AgilityRig.move(bench);

    assertThat(swing(zombie()).damage()).isCloseTo(SWING, within(1.0E-9D));

    AgilityRig.airborne(bench, 3);

    assertThat(swing(zombie()).damage()).isCloseTo(SWING, within(1.0E-9D));
  }

  @Test
  void aPlayerTakesHalfTheBonus() {
    learn(3, 1);
    sharpSword();
    AgilityRig.airborne(bench, 6);
    FakePlayer rival = bench.platform.player("Rival", 2D, SignatureBench.Y, 0.5D);

    assertThat(swing(rival).damage()).isCloseTo(SWING + 0.5D * SHARPNESS_TWO, within(1.0E-9D));
  }

  @Test
  void anAirborneNaturalKillRefundsOneSkyrunnerCharge() {
    learn(1, 2);
    AgilityRig.airborne(bench, 6);
    skyrunner.setCharges(bench.player, 0, 2);

    Moves.death(bench, zombie(), bench.player, 0);

    assertThat(charges()).isEqualTo(1);
  }

  @Test
  void refundsStopAtSkyrunnersMaximumAndWaitTheSpacing() throws InterruptedException {
    learn(1, 2);
    AgilityRig.airborne(bench, 6);
    skyrunner.setCharges(bench.player, 2, 2);

    Moves.death(bench, zombie(), bench.player, 0);

    assertThat(charges()).isEqualTo(2);

    skyrunner.setCharges(bench.player, 0, 2);
    Moves.death(bench, zombie(), bench.player, 0);
    Moves.death(bench, zombie(), bench.player, 0);

    assertThat(charges()).isEqualTo(1);

    Thread.sleep(450L);
    Moves.death(bench, zombie(), bench.player, 0);

    assertThat(charges()).isEqualTo(2);
  }

  @Test
  void spawnerAndPlayerKillsRefundNothing() {
    learn(3, 2);
    AgilityRig.airborne(bench, 6);
    skyrunner.setCharges(bench.player, 0, 2);
    TestMob caged = zombie();
    MobOrigin.record(caged, CreatureSpawnEvent.Reason.SPAWNER);

    Moves.death(bench, caged, bench.player, 0);
    Moves.death(bench, bench.platform.player("Rival", 2D, SignatureBench.Y, 0.5D), bench.player, 0);

    assertThat(charges()).isZero();
  }

  @Test
  void anExperienceBottleOrbDoesNothing() {
    learn(3, 2);
    AgilityRig.airborne(bench, 6);
    skyrunner.setCharges(bench.player, 0, 2);

    bench.adapt.post(new PlayerExpChangeEvent(bench.player, 10));

    assertThat(charges()).isZero();
  }

  @Test
  void theSecondLevelAlsoGivesBackTheDashCharge() {
    learn(2, 2);
    AgilityRig.airborne(bench, 6);
    skyrunner.setCharges(bench.player, 0, 2);

    Moves.death(bench, zombie(), bench.player, 0);

    assertThat(charges()).isEqualTo(2);
  }

  private void learn(int level, int skyrunnerLevel) {
    bench.ability("enchanting", "agility", AbilitySlot.SECOND, level);
    skyrunner = AgilityRig.learn(bench, Skyrunner.class, skyrunnerLevel);
  }

  private void sharpSword() {
    bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("sharpness", 2));
  }

  private EntityDamageByEntityEvent swing(LivingRef target) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), SWING, false, FinalDamage.IDENTITY));
  }

  private int charges() {
    return skyrunner.charges.getOrDefault(bench.player.uuid(), 0);
  }

  private TestMob zombie() {
    return TestMob.spawn(bench.platform, "zombie", 2D, 0.5D);
  }
}
