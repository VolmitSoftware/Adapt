package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Blocking, first ability: Rune Shield puts weapon and armor books on a shield. */
class RuneShieldTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id PROTECTION = Id.minecraft("protection");

  @Test
  void protectionGoesOnAtLevelTwoAndCutsDamageWhileRaised() {
    bench.ability("enchanting", "blocking", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "blocking", AbilitySlot.FIRST, RuneShield.class)).isNotNull();

    InventoryClickEvent click = Moves.bookClick(bench, FakeItem.tool("shield", 336), Moves.book("protection", 4));

    assertThat(click.currentItem().enchantments()).containsEntry(PROTECTION, 2);
    bench.player.inventory().setOffHand(click.currentItem());
    bench.player.setBlocking(true);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    assertThat(Moves.hit(bench, zombie, bench.player, 10D).damage()).isCloseTo(9.2D, within(1.0E-9D));
  }

  @Test
  void sharpnessComesAtTheTopLevelAndAddsToHits() {
    bench.ability("enchanting", "blocking", AbilitySlot.FIRST, 3);

    InventoryClickEvent click = Moves.bookClick(bench, FakeItem.tool("shield", 336), Moves.book("sharpness", 4));

    bench.player.inventory().setOffHand(click.currentItem());
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    assertThat(Moves.hit(bench, bench.player, zombie, 2D).damage()).isCloseTo(4.5D, within(1.0E-9D));
  }

  @Test
  void thornsWaitsForTheSecondLevel() {
    bench.ability("enchanting", "blocking", AbilitySlot.FIRST, 1);

    InventoryClickEvent click = Moves.bookClick(bench, FakeItem.tool("shield", 336), Moves.book("thorns", 2));

    assertThat(click.cursor().isEmpty()).isFalse();
    assertThat(click.currentItem().enchantments()).isEmpty();
  }
}
