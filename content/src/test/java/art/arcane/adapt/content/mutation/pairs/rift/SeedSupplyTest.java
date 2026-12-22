package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Herbalism, second ability: Seed Supply refills a dry seed slot from the ender chest. */
class SeedSupplyTest {
  private static final Id SEEDS = Id.minecraft("wheat_seeds");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void onlyOrdinarySeedsLeaveTheEnderChest() {
    SeedSupply supply = learn(3);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    bench.upgrade("rift", PocketRealm.class, 1);
    FakeItem special = seeds(20);
    special.setDisplayName("Heirloom");
    bench.player.enderChest().setItem(0, special);
    bench.player.enderChest().setItem(1, seeds(12));
    runDry(supply);
    assertThat(bench.player.inventory().item(0).amount()).isEqualTo(12);
    assertThat(bench.player.inventory().item(0).isSimilar(seeds(1))).isTrue();
    assertThat(bench.player.enderChest().item(0).amount()).isEqualTo(20);
  }

  @Test
  void aSeedSlotThatRunsDryRefillsTwentyFourFromTheEnderChest() {
    SeedSupply supply = learn(1);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    bench.upgrade("rift", PocketRealm.class, 1);
    bench.player.enderChest().addItem(seeds(40));

    runDry(supply);

    assertThat(bench.player.inventory().item(0).type()).isEqualTo(SEEDS);
    assertThat(bench.player.inventory().item(0).amount()).isEqualTo(24);
    assertThat(bench.player.enderChest().contains(SEEDS, 16)).isTrue();
    assertThat(bench.player.enderChest().contains(SEEDS, 17)).isFalse();
  }

  @Test
  void theTopLevelRefillsAWholeStack() {
    SeedSupply supply = learn(3);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    bench.upgrade("rift", PocketRealm.class, 1);
    bench.player.enderChest().addItem(seeds(64));
    bench.player.enderChest().addItem(seeds(10));

    runDry(supply);

    assertThat(bench.player.inventory().item(0).amount()).isEqualTo(64);
  }

  @Test
  void withoutPocketRealmNothingIsRefilled() {
    SeedSupply supply = learn(3);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    bench.player.enderChest().addItem(seeds(40));

    runDry(supply);

    assertThat(bench.player.inventory().item(0).isEmpty()).isTrue();
  }

  @Test
  void withoutWildgrowthNothingIsRefilled() {
    SeedSupply supply = learn(3);
    bench.upgrade("rift", PocketRealm.class, 1);
    bench.player.enderChest().addItem(seeds(40));

    runDry(supply);

    assertThat(bench.player.inventory().item(0).isEmpty()).isTrue();
    assertThat(bench.player.enderChest().contains(SEEDS, 40)).isTrue();
  }

  private SeedSupply learn(int level) {
    bench.ability("rift", "herbalism", AbilitySlot.SECOND, level);
    return bench.handler("rift", "herbalism", AbilitySlot.SECOND, SeedSupply.class);
  }

  private void runDry(SeedSupply supply) {
    bench.player.inventory().setItem(0, seeds(3));
    supply.onTick();
    bench.advance(2);
    bench.player.inventory().clear(0);
    supply.onTick();
    bench.advance(2);
  }

  private static FakeItem seeds(int amount) {
    FakeItem item = FakeItem.of("wheat_seeds");
    item.setAmount(amount);
    return item;
  }
}
