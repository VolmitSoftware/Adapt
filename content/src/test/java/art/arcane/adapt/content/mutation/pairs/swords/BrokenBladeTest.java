package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Unarmed, third ability: Broken Blade starts Combo Chain when you swap from the sword to bare hands. */
class BrokenBladeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private final ItemRef sword = FakeItem.tool("iron_sword", 250);

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillUnarmed.class));
    bench.player.inventory().setHeldSlot(0);
    bench.player.holding(sword);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void swappingFromTheSwordToAnEmptySlotMidFightStartsTwoStacksAtTheFirstLevel() {
    UnbrokenCombo combo = learn(1);
    swordHit();

    swapTo(1);

    assertThat(stacks(combo)).isEqualTo(2);
  }

  @Test
  void theTopLevelStartsFourStacks() {
    UnbrokenCombo combo = learn(3);
    swordHit();

    swapTo(1);

    assertThat(stacks(combo)).isEqualTo(4);
  }

  @Test
  void swappingOutsideAFightGivesNothing() {
    UnbrokenCombo combo = learn(3);

    swapTo(1);

    assertThat(stacks(combo)).isZero();
  }

  @Test
  void swappingToASlotHoldingABlockGivesNothing() {
    UnbrokenCombo combo = learn(3);
    bench.player.inventory().setItem(1, FakeItem.of("cobblestone"));
    swordHit();

    swapTo(1);

    assertThat(stacks(combo)).isZero();
  }

  @Test
  void aSwapInsideTheCooldownGivesNothing() {
    UnbrokenCombo combo = learn(3);
    swordHit();
    swapTo(1);
    combo.combo.drop(bench.player);
    bench.player.inventory().setHeldSlot(0);
    swordHit();

    swapTo(1);

    assertThat(stacks(combo)).isZero();
  }

  @Test
  void aFightWithoutTheSwordDoesNotCount() {
    UnbrokenCombo combo = learn(3);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.kit.hit(bench.player, TargetingMob.monster(bench, 1.5D, 0.5D), 2D, false);

    bench.adapt.post(new PlayerItemBreakEvent(bench.player, sword));

    assertThat(stacks(combo)).isZero();
  }

  @Test
  void aSwordBreakingMidFightStillStartsStacks() {
    UnbrokenCombo combo = learn(1);
    swordHit();

    bench.adapt.post(new PlayerItemBreakEvent(bench.player, sword));

    assertThat(stacks(combo)).isEqualTo(2);
  }

  @Test
  void aPickaxeBreakingMidFightGivesNothing() {
    UnbrokenCombo combo = learn(3);
    swordHit();

    bench.adapt.post(new PlayerItemBreakEvent(bench.player, FakeItem.tool("iron_pickaxe", 250)));

    assertThat(stacks(combo)).isZero();
  }

  @Test
  void withoutUnbrokenComboNoStacksStart() {
    bench.ability("swords", "unarmed", AbilitySlot.THIRD, 3);
    UnbrokenCombo combo = (UnbrokenCombo) bench.registry.getAdaptation(UnbrokenCombo.ID);
    swordHit();

    swapTo(1);

    assertThat(stacks(combo)).isZero();
  }

  @Test
  void droppingTheSwordNoLongerCounts() {
    UnbrokenCombo combo = learn(3);
    swordHit();

    bench.adapt.post(new PlayerDropItemEvent(bench.player, new FakeItemEntity(bench.player.location(), sword)));

    assertThat(stacks(combo)).isZero();
  }

  @Test
  void aSwapFollowsThePlayerWithoutShards() {
    learn(1);
    swordHit();
    try (SwordsCueSpy spy = new SwordsCueSpy()) {
      swapTo(1);

      List<SwordsCueSpy.Sent> sent = spy.named("broken_blade");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).entity()).isEqualTo(bench.player);
      assertThat(sent.get(0).args().flag("broke")).isFalse();
      assertThat(sent.get(0).fallbackParticles()).containsOnly(Id.minecraft("white_ash"));
    }
  }

  @Test
  void onlyABreakSetsBroke() {
    learn(1);
    swordHit();
    try (SwordsCueSpy spy = new SwordsCueSpy()) {
      bench.adapt.post(new PlayerItemBreakEvent(bench.player, sword));

      List<SwordsCueSpy.Sent> sent = spy.named("broken_blade");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).args().flag("broke")).isTrue();
      assertThat(sent.get(0).fallbackParticles()).containsOnly(Id.minecraft("crit"));
    }
  }

  private void swordHit() {
    bench.kit.hit(bench.player, TargetingMob.monster(bench, 1.5D, 0.5D), 2D, false);
  }

  private void swapTo(int slot) {
    int previous = bench.player.inventory().heldSlot();
    bench.adapt.post(new PlayerItemHeldEvent(bench.player, previous, slot));
    bench.player.inventory().setHeldSlot(slot);
  }

  private int stacks(UnbrokenCombo combo) {
    return combo.combo.stacks(bench.player, 3_000L, System.currentTimeMillis());
  }

  private UnbrokenCombo learn(int level) {
    bench.ability("swords", "unarmed", AbilitySlot.THIRD, level);
    assertThat(bench.handler("swords", "unarmed", AbilitySlot.THIRD, BrokenBlade.class)).isNotNull();
    return bench.upgrade("unarmed", UnbrokenCombo.class, 1);
  }
}
