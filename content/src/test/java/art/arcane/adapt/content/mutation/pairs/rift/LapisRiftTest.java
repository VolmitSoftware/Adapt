package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Enchanting, first ability: Lapis Rift tops the table's lapis up from the ender chest. */
class LapisRiftTest {
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeContainer table;
  private BlockRef block;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillEnchanting.class));
    bench.world.set(3, SignatureBench.Y, 0, "enchanting_table");
    block = bench.world.blockAt(3, SignatureBench.Y, 0);
    table = new FakeContainer(2);
    bench.player.openMenu(table, new Loc(bench.world, 3D, SignatureBench.Y, 0D));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstLevelDrawsOneLapis() {
    learn(1);
    bench.upgrade("rift", PocketRealm.class, 1);
    lapisInEnderChest(10);

    prepare();

    assertThat(table.item(1).type()).isEqualTo(LAPIS);
    assertThat(table.item(1).amount()).isEqualTo(1);
    assertThat(bench.player.enderChest().contains(LAPIS, 9)).isTrue();
    assertThat(bench.player.enderChest().contains(LAPIS, 10)).isFalse();
  }

  @Test
  void theTopLevelFillsUpToThree() {
    learn(3);
    bench.upgrade("rift", PocketRealm.class, 1);
    lapisInEnderChest(10);
    FakeItem one = FakeItem.of("lapis_lazuli");
    table.setItem(1, one);

    prepare();

    assertThat(table.item(1).amount()).isEqualTo(3);
    assertThat(bench.player.enderChest().contains(LAPIS, 8)).isTrue();
    assertThat(bench.player.enderChest().contains(LAPIS, 9)).isFalse();
  }

  @Test
  void withoutPocketRealmNoLapisMoves() {
    learn(3);
    lapisInEnderChest(10);

    prepare();

    assertThat(table.item(1) == null || table.item(1).isEmpty()).isTrue();
  }

  private void learn(int level) {
    bench.ability("rift", "enchanting", AbilitySlot.FIRST, level);
    assertThat(bench.handler("rift", "enchanting", AbilitySlot.FIRST, LapisRift.class)).isNotNull();
  }

  private void lapisInEnderChest(int amount) {
    FakeItem lapis = FakeItem.of("lapis_lazuli");
    lapis.setAmount(amount);
    bench.player.enderChest().addItem(lapis);
  }

  private void prepare() {
    bench.adapt.post(new PrepareItemEnchantEvent(bench.player, block, FakeItem.of("iron_sword"), 0, List.of()));
    bench.advance(2);
  }
}
