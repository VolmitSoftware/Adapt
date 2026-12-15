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

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Stealth, third ability: Blind Side brings Executioner's Edge in sooner on an unseen target. */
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
  void anUnseenTargetAtFortyPercentTakesTheFinishingBonusAtTheFirstLevel() {
    learn(1);

    assertThat(unseenHitAt(8D)).isGreaterThan(unseenHitAt(20D));
  }

  @Test
  void theFirstLevelLeavesATargetAboveFortyPercentAlone() {
    learn(1);

    assertThat(unseenHitAt(9D)).isEqualTo(unseenHitAt(20D));
  }

  @Test
  void theTopLevelReachesFiftyPercent() {
    learn(3);

    assertThat(unseenHitAt(10D)).isGreaterThan(unseenHitAt(20D));
  }

  @Test
  void aSpectatorCannotBreakTheDuel() {
    learn(3);
    FakePlayer witness = bench.platform.player("Witness", 0.75D, SignatureBench.Y, 0.5D);
    bench.adapt.join(witness);
    witness.setGameMode(GameMode.SPECTATOR);
    assertThat(unseenHitAt(10D)).isGreaterThan(unseenHitAt(20D));
    witness.setGameMode(GameMode.SURVIVAL);
    assertThat(unseenHitAt(10D)).isEqualTo(unseenHitAt(20D));
  }

  @Test
  void aSeenTargetAtFortyPercentGetsNoFinishingBonus() {
    learn(3);

    assertThat(hitAt(8D, false)).isEqualTo(hitAt(20D, false));
  }

  @Test
  void withoutDuelistsVerdictNothingChanges() {
    bench.ability("swords", "stealth", AbilitySlot.THIRD, 3);

    assertThat(unseenHitAt(8D)).isEqualTo(unseenHitAt(20D));
  }

  private double unseenHitAt(double health) {
    return hitAt(health, true);
  }

  private double hitAt(double health, boolean sneaking) {
    bench.player.setSneaking(sneaking);
    TargetingMob zombie = TargetingMob.monster(bench, 2.5D, 0.5D);
    zombie.setHealth(health);
    double damage = bench.kit.hit(bench.player, zombie, 4D, false).damage();
    zombie.remove();
    return damage;
  }

  private void learn(int level) {
    bench.ability("swords", "stealth", AbilitySlot.THIRD, level);
    assertThat(bench.handler("swords", "stealth", AbilitySlot.THIRD, BlindSide.class)).isNotNull();
    bench.upgrade("swords", DuelistsVerdict.class, 1);
  }
}
