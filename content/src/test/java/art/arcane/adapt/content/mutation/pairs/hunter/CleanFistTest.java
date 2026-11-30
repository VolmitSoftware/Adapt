package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Unarmed, third ability: Clean Fist turns bare-hand kills into trophy kills. */
class CleanFistTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "unarmed", SkillUnarmed.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void bareHandKillsBringInTrophies() {
    hunter.relearn(AbilitySlot.THIRD, 1);

    assertThat(trophies()).isPositive();
  }

  @Test
  void theTopLevelRollsTheFullChance() {
    hunter.relearn(AbilitySlot.THIRD, 3);

    assertThat(trophies()).isPositive();
  }

  @Test
  void swordKillsBringInNothing() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    hunter.bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(trophies()).isZero();
  }

  private int trophies() {
    for (int i = 0; i < 30; i++) {
      hunter.kill(hunter.mob("cow", 0.5D, 2.5D));
    }
    return hunter.count("leather");
  }
}
