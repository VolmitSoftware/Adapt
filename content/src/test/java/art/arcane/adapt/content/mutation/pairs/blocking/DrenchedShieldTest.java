package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Seaborne, third ability: Drenched Shield mends a wet shield. */
class DrenchedShieldTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "seaborne", SkillSeaborne.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aWetShieldMendsSometimes() {
    shield.ability(AbilitySlot.THIRD, 3, DrenchedShield.class);
    shieldWith(100);
    shield.bench.player.setInWater(true);
    for (int hit = 0; hit < 60; hit++) {
      wear(1);
    }
    shield.bench.advance(1);

    assertThat(shield.bench.player.inventory().offHand().damage()).isLessThan(100);
  }

  @Test
  void theFirstLevelMendsLessOften() {
    shield.ability(AbilitySlot.THIRD, 1, DrenchedShield.class);
    shieldWith(300);
    shield.bench.player.setInWater(true);
    for (int hit = 0; hit < 80; hit++) {
      wear(1);
    }
    shield.bench.advance(1);

    assertThat(shield.bench.player.inventory().offHand().damage()).isLessThan(300).isGreaterThan(300 - (80 * 5));
  }

  @Test
  void aDryShieldNeverMends() {
    shield.ability(AbilitySlot.THIRD, 3, DrenchedShield.class);
    shieldWith(100);
    for (int hit = 0; hit < 40; hit++) {
      wear(1);
    }
    shield.bench.advance(1);

    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(100);
  }

  private FakeItem shieldWith(int damage) {
    FakeItem shield = FakeItem.tool("shield", 336);
    shield.setDamage(damage);
    shield().bench.player.inventory().setOffHand(shield);
    return shield;
  }

  private PlayerItemDamageEvent wear(int amount) {
    return shield().bench.adapt.post(new PlayerItemDamageEvent(shield().bench.player, shield().bench.player.inventory().offHand(), amount, amount));
  }

  private int carried(String item) {
    return shield().bench.count(Id.minecraft(item));
  }

  private ShieldBench shield() {
    return shield;
  }
}
