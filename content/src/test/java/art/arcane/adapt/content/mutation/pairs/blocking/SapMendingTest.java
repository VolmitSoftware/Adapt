package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Herbalism, second ability: Sap Mending feeds bone meal and seeds to the shield. */
class SapMendingTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "herbalism", SkillHerbalism.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void boneMealMendsTenAtTheFirstLevel() {
    shield.ability(AbilitySlot.SECOND, 1, SapMending.class);
    FakeItem held = shieldWith(50);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("bone_meal"), 64));

    rollUntilEaten("bone_meal");

    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(40);
  }

  @Test
  void seedsMendFourAtTheTopLevel() {
    shield.ability(AbilitySlot.SECOND, 3, SapMending.class);
    shieldWith(50);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("wheat_seeds"), 64));

    rollUntilEaten("wheat_seeds");

    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(46);
  }

  @Test
  void anEmptyPackMendsNothing() {
    shield.ability(AbilitySlot.SECOND, 3, SapMending.class);
    shieldWith(50);
    for (int hit = 0; hit < 30; hit++) {
      wear(1);
      shield.bench.advance(1);
    }

    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(50);
  }

  private void rollUntilEaten(String item) {
    for (int hit = 0; hit < 200 && carried(item) == 64; hit++) {
      wear(1);
    }
    shield.bench.advance(1);
    assertThat(carried(item)).isEqualTo(63);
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
