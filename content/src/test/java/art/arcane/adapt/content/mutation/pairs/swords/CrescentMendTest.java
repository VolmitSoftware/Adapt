package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Blocking, third ability: Crescent Mend repairs the off-hand shield on a sword kill. */
class CrescentMendTest {
  private static final Id SHIELD = Id.minecraft("shield");

  @TempDir
  Path data;

  private RiposteBench swords;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillBlocking.class, "blocking", AbilitySlot.THIRD);
    FakeItem shield = FakeItem.tool("shield", 336);
    shield.setDamage(50);
    swords.bench.player.inventory().setOffHand(shield);
    swords.bench.player.setCooldown(SHIELD, 100);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSwordKillMendsTheShieldAndCutsItsCooldown() {
    swords.ability(1);
    assertThat(swords.handler(CrescentMend.class)).isNotNull();

    swords.kill(swords.zombie);

    assertThat(swords.bench.player.inventory().offHand().damage()).isEqualTo(45);
    assertThat(swords.bench.player.cooldownTicks(SHIELD)).isEqualTo(80);
  }

  @Test
  void theTopLevelMendsMore() {
    swords.ability(3);

    swords.kill(swords.zombie);

    assertThat(swords.bench.player.inventory().offHand().damage()).isEqualTo(35);
    assertThat(swords.bench.player.cooldownTicks(SHIELD)).isEqualTo(40);
  }

  @Test
  void aKillWithoutASwordMendsNothing() {
    swords.ability(3);
    swords.bench.player.holding(FakeItem.empty());

    swords.kill(swords.zombie);

    assertThat(swords.bench.player.inventory().offHand().damage()).isEqualTo(50);
  }
}
