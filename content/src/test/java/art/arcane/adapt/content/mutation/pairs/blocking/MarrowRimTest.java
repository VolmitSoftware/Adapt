package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Trag'oul, second ability: Marrow Rim spends bones on shield wear. */
class MarrowRimTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "tragoul", SkillTragOul.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void theTopLevelSpendsABoneOnEveryWear() {
    shield.ability(AbilitySlot.SECOND, 3, MarrowRim.class);
    shieldWith(0);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("bone"), 2));

    assertThat(wear(3).damage()).isZero();
    assertThat(carried("bone")).isEqualTo(1);
  }

  @Test
  void theFirstLevelSpendsOnlySometimes() {
    shield.ability(AbilitySlot.SECOND, 1, MarrowRim.class);
    shieldWith(0);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("bone"), 64));
    int paid = 0;
    for (int hit = 0; hit < 60; hit++) {
      paid += wear(3).damage() == 0 ? 1 : 0;
    }

    assertThat(paid).isBetween(5, 40);
    assertThat(carried("bone")).isEqualTo(64 - paid);
  }

  @Test
  void withoutBonesTheShieldWears() {
    shield.ability(AbilitySlot.SECOND, 3, MarrowRim.class);
    shieldWith(0);

    assertThat(wear(3).damage()).isEqualTo(3);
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
