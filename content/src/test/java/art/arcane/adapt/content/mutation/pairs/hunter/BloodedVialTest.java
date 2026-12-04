package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Brewing, third ability: Blooded Vial drops a strength draught from trailed kills. */
class BloodedVialTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private StalkersTrail trail;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "brewing", SkillBrewing.class);
    hunter.mutateOnly();
    trail = hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void trailedKillsLeaveVialsThatGiveStrength() {
    hunter.relearn(AbilitySlot.THIRD, 3);

    ItemRef vial = vialFrom(true);

    assertThat(vial).isNotNull();
    hunter.bench.adapt.post(new PlayerItemConsumeEvent(hunter.bench.player, vial, Hand.MAIN_HAND, null));
    assertThat(hunter.bench.player.effect(HunterKit.STRENGTH).durationTicks()).isEqualTo(1200);
  }

  @Test
  void aVialSaysWhatItGivesInItsLore() {
    hunter.relearn(AbilitySlot.THIRD, 3);

    ItemRef vial = vialFrom(true);

    assertThat(vial).isNotNull();
    assertThat(String.join("\n", vial.lore())).contains("Strength lasts").contains("1 minutes");
  }

  @Test
  void theFirstLevelLeavesVialsToo() {
    hunter.relearn(AbilitySlot.THIRD, 1);

    assertThat(vialFrom(true)).isNotNull();
  }

  @Test
  void untrailedKillsLeaveNoVial() {
    hunter.relearn(AbilitySlot.THIRD, 3);

    assertThat(vialFrom(false)).isNull();
  }

  private ItemRef vialFrom(boolean trailed) {
    for (int i = 0; i < 120; i++) {
      HunterMob zombie = hunter.zombie(0.5D, 2.5D);
      if (trailed) {
        trail.wounds.mark(hunter.bench.player, zombie, 2_000L, 32D, 64);
      }
      hunter.kill(zombie);
    }
    for (ItemRef item : hunter.bench.player.inventory().contents()) {
      if (item != null && item.type().equals(Id.minecraft("honey_bottle"))) {
        return item;
      }
    }
    return null;
  }
}
