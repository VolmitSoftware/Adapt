package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Enchanting, second ability: Unbreaking Temper mends Unbreaking shields. */
class UnbreakingTemperTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "enchanting", SkillEnchanting.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void anUnbreakingShieldMendsSometimes() {
    shield.ability(AbilitySlot.SECOND, 3, UnbreakingTemper.class);
    shieldWith(100).enchant("unbreaking", 3);
    for (int hit = 0; hit < 30; hit++) {
      wear(1);
    }
    shield.bench.advance(1);

    assertThat(shield.bench.player.inventory().offHand().damage()).isLessThan(100);
  }

  @Test
  void theFirstLevelWithOneUnbreakingStillMends() {
    shield.ability(AbilitySlot.SECOND, 1, UnbreakingTemper.class);
    shieldWith(300).enchant("unbreaking", 1);
    for (int hit = 0; hit < 100; hit++) {
      wear(1);
    }
    shield.bench.advance(1);

    assertThat(shield.bench.player.inventory().offHand().damage()).isLessThan(300);
  }

  @Test
  void aPlainShieldNeverMends() {
    shield.ability(AbilitySlot.SECOND, 3, UnbreakingTemper.class);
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
