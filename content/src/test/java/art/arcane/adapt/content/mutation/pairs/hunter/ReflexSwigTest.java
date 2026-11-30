package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Brewing, second ability: Reflex Swig drinks a hotbar potion on a heavy hit. */
class ReflexSwigTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "brewing", SkillBrewing.class);
    FakeItem potion = new FakeItem(Id.minecraft("potion"), 2);
    potion.setPotionContents(PotionContents.of(Id.minecraft("healing")));
    hunter.bench.player.inventory().setItem(0, potion);
    hunter.bench.player.setHealth(12D);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHitBelowHalfHealthDrinksAHealingPotion() {
    hunter.learn(AbilitySlot.SECOND, 1);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 4D);

    assertThat(hunter.bench.player.health()).isGreaterThan(12D);
    assertThat(hunter.bench.player.inventory().item(0).amount()).isEqualTo(1);
  }

  @Test
  void aSecondHitInsideTheCooldownDrinksNothing() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 4D);
    hunter.bench.player.setHealth(12D);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 4D);

    assertThat(hunter.bench.player.inventory().item(0).amount()).isEqualTo(1);
  }

  @Test
  void aLightHitDrinksNothing() {
    hunter.learn(AbilitySlot.SECOND, 3);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 1D);

    assertThat(hunter.bench.player.inventory().item(0).amount()).isEqualTo(2);
  }
}
