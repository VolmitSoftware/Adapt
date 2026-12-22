package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Stealth, third ability: Blind Side brings Executioner's Edge in sooner on a target first struck unseen. */
class BlindSideTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillStealth.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenOpeningThenASeenHitAtFortyPercentTakesTheFinishingBonusAtTheFirstLevel() {
    learn(1);
    double plain = freshHitAt(20D, false);
    TargetingMob zombie = zombie();
    open(zombie);

    assertThat(seenHitAt(zombie, 8D)).isGreaterThan(plain);
  }

  @Test
  void theSameSeenHitAfterTheMarkExpiresGetsNothing() {
    learn(1);
    double plain = freshHitAt(20D, false);
    TargetingMob zombie = zombie();
    open(zombie);
    marks().put(zombie.uuid(), System.currentTimeMillis() - 1L);

    assertThat(seenHitAt(zombie, 8D)).isEqualTo(plain);
  }

  @Test
  void aTargetFirstHitWhileSeenNeverGetsTheBonus() {
    learn(3);
    double plain = freshHitAt(20D, false);
    TargetingMob zombie = zombie();
    seenHitAt(zombie, 20D);

    assertThat(seenHitAt(zombie, 8D)).isEqualTo(plain);
  }

  @Test
  void theFirstLevelLeavesAMarkedTargetAboveFortyPercentAlone() {
    learn(1);
    double plain = freshHitAt(20D, false);
    TargetingMob zombie = zombie();
    open(zombie);

    assertThat(seenHitAt(zombie, 9D)).isEqualTo(plain);
  }

  @Test
  void theTopLevelReachesFiftyPercent() {
    learn(3);
    double plain = freshHitAt(20D, false);
    TargetingMob zombie = zombie();
    open(zombie);

    assertThat(seenHitAt(zombie, 10D)).isGreaterThan(plain);
  }

  @Test
  void anUnseenHitStillTakesTheBonusWithoutAMark() {
    learn(1);

    assertThat(freshHitAt(8D, true)).isGreaterThan(freshHitAt(20D, true));
  }

  @Test
  void aSecondMonsterNearbyBlocksTheBonusAsItDoesForVerdict() {
    learn(3);
    TargetingMob.monster(bench, 0.5D, 3.5D);
    double plain = freshHitAt(20D, false);
    TargetingMob zombie = zombie();
    open(zombie);

    assertThat(seenHitAt(zombie, 8D)).isEqualTo(plain);
  }

  @Test
  void belowThirtyPercentBlindSideLeavesTheHitToVerdict() {
    learn(3);
    double verdictOnly = freshHitAt(5D, false);
    TargetingMob zombie = zombie();
    open(zombie);

    assertThat(seenHitAt(zombie, 5D)).isEqualTo(verdictOnly);
  }

  @Test
  void theMarkIsNotRefreshedByLaterUnseenHits() {
    learn(3);
    TargetingMob zombie = zombie();
    open(zombie);
    long until = System.currentTimeMillis() + 100L;
    marks().put(zombie.uuid(), until);

    open(zombie);

    assertThat(marks().get(zombie.uuid())).isEqualTo(until);
  }

  @Test
  void aSpectatorCannotBreakTheDuel() {
    learn(3);
    FakePlayer witness = bench.platform.player("Witness", 0.75D, SignatureBench.Y, 0.5D);
    bench.adapt.join(witness);
    witness.setGameMode(GameMode.SPECTATOR);
    assertThat(freshHitAt(10D, true)).isGreaterThan(freshHitAt(20D, true));
    witness.setGameMode(GameMode.SURVIVAL);
    assertThat(freshHitAt(10D, true)).isEqualTo(freshHitAt(20D, true));
  }

  @Test
  void withoutDuelistsVerdictNothingChanges() {
    bench.ability("swords", "stealth", AbilitySlot.THIRD, 3);
    TargetingMob zombie = zombie();
    open(zombie);

    assertThat(seenHitAt(zombie, 8D)).isEqualTo(freshHitAt(20D, false));
  }

  @Test
  void theUnseenOpeningShowsTheAttackerAloneAMarkThatEnds() {
    learn(1);
    TargetingMob zombie = zombie();
    try (SwordsCueSpy spy = new SwordsCueSpy()) {
      open(zombie);

      List<SwordsCueSpy.Sent> sent = spy.named("blindside_mark");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).entity()).isEqualTo(bench.player);
      assertThat(sent.get(0).args().entity("target", null)).isEqualTo(zombie.uuid());
      assertThat(sent.get(0).args().number("height", 0D)).isEqualTo(zombie.height() * 0.6D);

      bench.advance(13);
      assertThat(sent.get(0).attach().ended()).isTrue();

      seenHitAt(zombie, 20D);
      assertThat(spy.named("blindside_mark")).hasSize(1);
    }
  }

  private TargetingMob zombie() {
    return TargetingMob.monster(bench, 2.5D, 0.5D);
  }

  /** The opening strike: a sneaking hit at full health, which the zombie does not see. */
  private void open(TargetingMob zombie) {
    zombie.setHealth(20D);
    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, zombie, 4D, false);
    bench.player.setSneaking(false);
  }

  private double seenHitAt(TargetingMob zombie, double health) {
    bench.player.setSneaking(false);
    zombie.setHealth(health);
    return bench.kit.hit(bench.player, zombie, 4D, false).damage();
  }

  private Map<UUID, Long> marks() {
    BlindSide blindSide = bench.handler("swords", "stealth", AbilitySlot.THIRD, BlindSide.class);
    return blindSide.marks.get(bench.player.uuid());
  }

  private double freshHitAt(double health, boolean sneaking) {
    bench.player.setSneaking(sneaking);
    TargetingMob zombie = zombie();
    zombie.setHealth(health);
    double damage = bench.kit.hit(bench.player, zombie, 4D, false).damage();
    zombie.remove();
    bench.player.setSneaking(false);
    return damage;
  }

  private void learn(int level) {
    bench.ability("swords", "stealth", AbilitySlot.THIRD, level);
    assertThat(bench.handler("swords", "stealth", AbilitySlot.THIRD, BlindSide.class)).isNotNull();
    bench.upgrade("swords", DuelistsVerdict.class, 1);
  }
}
