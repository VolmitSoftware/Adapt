package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Unarmed, second ability: Honed Knuckles adds to Iron Fists while the ritual sharpness runs. */
class HonedKnucklesTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillUnarmed.class);
    swords.bench.player.setLevel(10);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSharpenedPlayersFistHitsHarder() {
    swords.ability("unarmed", AbilitySlot.SECOND, 1);
    swords.bench.handler("swords", "unarmed", AbilitySlot.SECOND, HonedKnuckles.class);
    swords.bench.upgrade("unarmed", TitanFists.class, 1);
    swords.ritual(1);
    double plain = punch();

    swords.grind();

    assertThat(punch()).isEqualTo(plain + 1D);
  }

  @Test
  void anUnsharpenedFistHitsAsUsual() {
    swords.ability("unarmed", AbilitySlot.SECOND, 3);
    swords.bench.upgrade("unarmed", TitanFists.class, 1);
    swords.ritual(1);

    double first = punch();

    assertThat(punch()).isEqualTo(first);
  }

  private double punch() {
    swords.bench.player.holding(FakeItem.empty());
    FakeLiving zombie = MutationKit.zombie(swords.bench.world, 1.5D, 61D, 0.5D);
    double damage = swords.bench.kit.hit(swords.bench.player, zombie, 2D, false).damage();
    swords.bench.player.holding(FakeItem.tool("iron_sword", 250));
    return damage;
  }
}
