package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Architect, second ability: Load-Bearing crumbles a carried block to soak a heavy hit. */
class LoadBearingTest {
  private static final Id COBBLE = Id.minecraft("cobblestone");
  private static final Id DIAMOND_BLOCK = Id.minecraft("diamond_block");

  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillArchitect.class));
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, SignatureBench.Y, 2.5D);
    zombie.setHealth(200D);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aHeavyHitFromAZombieSpendsOneBlockAndLosesThirtyPercentAtTheFirstLevel() {
    learn(1);
    assertThat(swords.bench.handler("swords", "architect", AbilitySlot.SECOND, LoadBearing.class)).isNotNull();
    carry(COBBLE, 16);

    assertThat(struck(zombie, 6D).damage()).isCloseTo(4.2D, within(1.0E-9D));
    assertThat(count(COBBLE)).isEqualTo(15);
  }

  @Test
  void theTopLevelCutsHalf() {
    learn(3);
    carry(COBBLE, 16);

    assertThat(struck(zombie, 6D).damage()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aHitOfTwoSpendsNothing() {
    learn(3);
    carry(COBBLE, 16);

    assertThat(struck(zombie, 2D).damage()).isCloseTo(2D, within(1.0E-9D));
    assertThat(count(COBBLE)).isEqualTo(16);
  }

  @Test
  void aPlayersHitIsCutByHalfTheLevelValueAndOnlyEveryThreeSeconds() {
    learn(1);
    carry(COBBLE, 16);
    FakePlayer rival = swords.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    swords.bench.adapt.join(rival);

    assertThat(struck(rival, 6D).damage()).isCloseTo(5.1D, within(1.0E-9D));
    assertThat(struck(rival, 6D).damage()).isCloseTo(6D, within(1.0E-9D));
    assertThat(struck(zombie, 6D).damage()).isCloseTo(4.2D, within(1.0E-9D));
  }

  @Test
  void aSecondCreatureHitInsideTheIntervalLandsInFull() {
    learn(3);
    carry(COBBLE, 16);
    struck(zombie, 6D);

    assertThat(struck(zombie, 6D).damage()).isCloseTo(6D, within(1.0E-9D));
    assertThat(count(COBBLE)).isEqualTo(15);
  }

  @Test
  void aDiamondBlockIsNeverSpent() {
    learn(3);
    carry(DIAMOND_BLOCK, 4);

    assertThat(struck(zombie, 6D).damage()).isCloseTo(6D, within(1.0E-9D));
    assertThat(count(DIAMOND_BLOCK)).isEqualTo(4);
  }

  @Test
  void fallDamageIsNotSoaked() {
    learn(3);
    carry(COBBLE, 16);

    EntityDamageEvent fall = swords.bench.adapt.post(new EntityDamageEvent(swords.bench.player, DamageCause.FALL,
        Id.minecraft("fall"), 8D, FinalDamage.IDENTITY));

    assertThat(fall.damage()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void withoutASwordInHandNothingIsSoaked() {
    learn(3);
    carry(COBBLE, 16);
    swords.bench.player.holding(FakeItem.tool("iron_axe", 250));

    assertThat(struck(zombie, 6D).damage()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aSoakedHitKeepsTempestFlowAndAnUnsoakedOneBreaksIt() throws InterruptedException {
    learn(1);
    carry(COBBLE, 16);
    swords.fillFlow(zombie);
    int full = SwordsKit.flowStacks(swords.bench.player);
    assertThat(full).isPositive();

    struck(zombie, 6D);
    assertThat(SwordsKit.flowStacks(swords.bench.player)).isEqualTo(full);
    Thread.sleep(60L);

    struck(zombie, 6D);
    assertThat(SwordsKit.flowStacks(swords.bench.player)).isZero();
  }

  private void learn(int level) {
    swords.bench.ability("swords", "architect", AbilitySlot.SECOND, level);
  }

  private void carry(Id type, int amount) {
    swords.bench.player.inventory().addItem(new FakeItem(type, amount));
  }

  private int count(Id type) {
    return swords.bench.count(type);
  }

  private EntityDamageByEntityEvent struck(EntityRef attacker, double damage) {
    return swords.bench.adapt.post(new EntityDamageByEntityEvent(swords.bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
