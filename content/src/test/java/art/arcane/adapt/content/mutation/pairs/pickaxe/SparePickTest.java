package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.LockedContainers;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Golemancy, third ability: Spare Pick brings a spare pickaxe from a golem's chest. */
class SparePickTest {
  private static final Id NETHERITE = Id.minecraft("netherite_pickaxe");

  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeGolems golems;
  private InventoryRef chest;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillGolemancy.class));
    bench.kit.mutate("pickaxe", "golemancy");
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    golems = new PickaxeGolems(bench.world, bench.player);
    chest = bench.world.set(6, 60, 6, "chest").blockAt(6, 60, 6).container();
    chest.setItem(0, FakeItem.tool("netherite_pickaxe", 2031));
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  @Test
  void aCopperGolemBringsTheSpareFromItsChest() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.THIRD, 1);
    golems.golem(GolemBody.COPPER, 4.5D, 20D, List.of(), List.of(), GolemAnchor.of(bench.world.uid(), 6, 60, 6));

    PickaxeKit.pactCatch(bench);

    assertThat(bench.player.inventory().contains(NETHERITE, 1)).isTrue();
    assertThat(chest.contains(NETHERITE, 1)).isFalse();
  }

  @Test
  void aChestTheOwnerMayNoLongerOpenGivesNoSpare() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.THIRD, 1);
    golems.golem(GolemBody.COPPER, 4.5D, 20D, List.of(), List.of(), GolemAnchor.of(bench.world.uid(), 6, 60, 6));

    try (LockedContainers claim = LockedContainers.register()) {
      PickaxeKit.pactCatch(bench);
    }

    assertThat(bench.player.inventory().contains(NETHERITE, 1)).isFalse();
    assertThat(chest.contains(NETHERITE, 1)).isTrue();
  }

  @Test
  void anIronGolemWithoutAGathererCoreBringsNothing() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.THIRD, 3);
    golems.golem(GolemBody.IRON, 4.5D, 20D, List.of(), List.of(), GolemAnchor.of(bench.world.uid(), 6, 60, 6));

    PickaxeKit.pactCatch(bench);

    assertThat(chest.contains(NETHERITE, 1)).isTrue();
  }

  @Test
  void aPickaxeAboutToBreakGetsASpareFromTheCopperGolemsChest() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.THIRD, 1);
    golems.golem(GolemBody.COPPER, 4.5D, 20D, List.of(), List.of(), GolemAnchor.of(bench.world.uid(), 6, 60, 6));

    wearTo(9);

    assertThat(bench.player.inventory().contains(NETHERITE, 1)).isTrue();
  }

  @Test
  void aHealthyPickaxeGetsNothing() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.THIRD, 3);
    golems.golem(GolemBody.COPPER, 4.5D, 20D, List.of(), List.of(), GolemAnchor.of(bench.world.uid(), 6, 60, 6));

    wearTo(11);

    assertThat(chest.contains(NETHERITE, 1)).isTrue();
  }

  @Test
  void aGolemOutOfRangeSendsNothing() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.THIRD, 1);
    golems.golem(GolemBody.COPPER, 40.5D, 20D, List.of(), List.of(), GolemAnchor.of(bench.world.uid(), 6, 60, 6));

    wearTo(5);

    assertThat(chest.contains(NETHERITE, 1)).isTrue();
  }

  @Test
  void aChestWithOnlyWornPickaxesSendsNothing() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.THIRD, 1);
    golems.golem(GolemBody.COPPER, 4.5D, 20D, List.of(), List.of(), GolemAnchor.of(bench.world.uid(), 6, 60, 6));
    chest.setItem(0, FakeItem.tool("netherite_pickaxe", 2031).withDamage(2025));

    wearTo(5);

    assertThat(bench.player.inventory().contains(NETHERITE, 1)).isFalse();
  }

  @Test
  void theCooldownHoldsASecondFetch() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.THIRD, 1);
    golems.golem(GolemBody.COPPER, 4.5D, 20D, List.of(), List.of(), GolemAnchor.of(bench.world.uid(), 6, 60, 6));
    chest.setItem(1, FakeItem.tool("diamond_pickaxe", 1561));

    wearTo(5);
    wearTo(4);

    assertThat(chest.contains(Id.minecraft("diamond_pickaxe"), 1)).isTrue();
  }

  /** One point of wear on the held pickaxe that leaves it {@code left} durability. */
  private void wearTo(int left) {
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250).withDamage(250 - left - 1);
    bench.player.holding(pickaxe);
    bench.adapt.post(new PlayerItemDamageEvent(bench.player, pickaxe, 1, 1));
  }
}
