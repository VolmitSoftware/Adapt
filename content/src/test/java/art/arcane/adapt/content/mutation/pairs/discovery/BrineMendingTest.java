package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryBetterMending;
import art.arcane.adapt.content.adaptation.discovery.upgraded.UnityPrime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Seaborne, third ability: Brine Mending repairs more per experience point while wet. */
class BrineMendingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillSeaborne.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryBetterMending.ID, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aWetMendRepairsMoreThanADryOne() {
    bench.ability("discovery", "seaborne", AbilitySlot.THIRD, 1);
    int dry = mend(false);

    int wet = mend(true);

    assertThat(wet).isGreaterThan(dry);
  }

  @Test
  void theTopLevelDoublesTheRepair() {
    bench.ability("discovery", "seaborne", AbilitySlot.THIRD, 3);
    int dry = mend(false);

    int wet = mend(true);

    assertThat(wet).isBetween(dry * 2 - 1, dry * 2 + 1);
  }

  @Test
  void withUnityPrimeAWetMendStillRepairsMoreThanADryOne() {
    bench.ability("discovery", "seaborne", AbilitySlot.THIRD, 1);
    bench.upgrade("discovery", UnityPrime.class, 1);
    int dry = mend(false);

    int wet = mend(true);

    assertThat(wet).isGreaterThan(dry);
  }

  @Test
  void aPlayerWhoHasNotLearnedItMendsAsUsualInWater() {
    bench.kit.mutate("discovery", "seaborne");
    int dry = mend(false);

    int wet = mend(true);

    assertThat(wet).isEqualTo(dry);
  }

  private int mend(boolean inWater) {
    FakeItem pick = FakeItem.tool(inWater ? "diamond_pickaxe" : "iron_pickaxe", 2000);
    pick.setDamage(1900);
    pick.setEnchantment(Id.minecraft("mending"), 1);
    bench.player.holding(pick);
    bench.player.setLevel(30);
    bench.player.setSneaking(true);
    bench.player.setInWater(inWater);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    return 1900 - bench.player.inventory().mainHand().damage();
  }
}
