package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation leading Agility, second ability: Plough Run digs the soft bank ahead of a sprinting shovel holder. */
class PloughRunTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private PloughRun plough;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillAgility.class));
    bench.player.holding(Ground.shovel());
    bench.world.set(0, Y - 1, 0, "stone");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "agility", AbilitySlot.SECOND, level, Map.of());
    plough = bench.handler("excavation", "agility", AbilitySlot.SECOND, PloughRun.class);
  }

  /** A bank of {@code type} {@code high} blocks tall and three wide across the run at {@code z}. */
  private void bank(int z, int high, String type) {
    for (int x = -1; x <= 1; x++) {
      for (int up = 0; up < high; up++) {
        bench.world.set(x, Y + up, z, type);
      }
    }
  }

  private void sprint() {
    bench.player.setSprinting(true);
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
    bench.advance(2);
  }

  private boolean open(int x, int y, int z) {
    return bench.world.blockAt(x, y, z).isAir();
  }

  private void fillPack() {
    for (int slot = 0; slot < bench.player.inventory().size(); slot++) {
      if (slot != bench.player.inventory().heldSlot()) {
        bench.player.inventory().setItem(slot, stack("stick", 64));
      }
    }
  }

  private static FakeItem stack(String type, int amount) {
    FakeItem item = FakeItem.of(type);
    item.setAmount(amount);
    return item;
  }

  private void spoil(PloughRun.Spoil choice) {
    bench.profile.getData().getPreferences().set(plough.getId().toString(), PloughRun.SPOIL.id(), choice.name());
    assertThat(plough.preference(bench.player, PloughRun.SPOIL)).isEqualTo(choice);
  }

  @Test
  void sprintingAtAThreeHighDirtFaceCutsTheCorridorAheadWithoutSlowing() {
    learn(1);
    bank(1, 3, "dirt");
    Vec3 run = new Vec3(0D, 0D, 0.28D);
    bench.player.setVelocity(run);

    sprint();

    assertThat(open(0, Y, 1)).isTrue();
    assertThat(open(0, Y + 1, 1)).isTrue();
    assertThat(open(0, Y + 2, 1)).isFalse();
    assertThat(open(1, Y, 1)).isFalse();
    assertThat(bench.count(Id.minecraft("dirt"))).isEqualTo(2);
    assertThat(bench.player.velocity()).isEqualTo(run);
    assertThat(bench.player.isSprinting()).isTrue();
  }

  @Test
  void levelThreeCutsAThreeByThreeCorridor() {
    learn(3);
    bank(1, 3, "sand");

    sprint();

    for (int x = -1; x <= 1; x++) {
      for (int up = 0; up < 3; up++) {
        assertThat(open(x, Y + up, 1)).as("x %d up %d", x, up).isTrue();
      }
    }
    assertThat(bench.count(Id.minecraft("sand"))).isEqualTo(9);
  }

  @Test
  void aOneBlockRiseIsNotCut() {
    learn(3);
    bank(1, 1, "dirt");

    sprint();

    assertThat(open(0, Y, 1)).isFalse();
  }

  @Test
  void noCutWithoutASprint() {
    learn(3);
    bank(1, 3, "dirt");
    bench.player.setSprinting(false);
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
    bench.advance(2);

    assertThat(open(0, Y, 1)).isFalse();
  }

  @Test
  void cutCellsLeadTheBodyByAtLeastOneBlockAtASimulated150MsPing() {
    assertThat(PloughRun.lead(0.28D, 150, 3)).isEqualTo(2);
    assertThat(PloughRun.lead(0.28D, 0, 3)).isEqualTo(1);
    assertThat(PloughRun.lead(0.6D, 400, 3)).isEqualTo(3);

    learn(1);
    bank(2, 2, "dirt");
    bench.player.pingMillis(150);

    sprint();

    assertThat(open(0, Y, 2)).isTrue();
    assertThat(open(0, Y + 1, 2)).isTrue();
  }

  @Test
  void withoutPingTheFaceTwoBlocksOutWaits() {
    learn(1);
    bank(2, 2, "dirt");
    bench.player.pingMillis(0);

    sprint();

    assertThat(open(0, Y, 2)).isFalse();
  }

  @Test
  void aFullInventoryWithSpoilKeepStopsTheRunAndShowsPackFull() {
    learn(1);
    bank(1, 2, "dirt");
    fillPack();

    sprint();

    assertThat(open(0, Y, 1)).isFalse();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Pack full"));
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void spoilDiscardDeletesPlainSoilAndStillStoresClayBalls() {
    learn(1);
    bench.world.set(0, Y, 1, "dirt");
    bench.world.set(0, Y + 1, 1, "clay");
    fillPack();
    Id clay = bench.world.blockAt(0, Y + 1, 1).drops(bench.player.inventory().mainHand(), bench.player).get(0).type();
    int free = bench.player.inventory().heldSlot() == 0 ? 1 : 0;
    bench.player.inventory().setItem(free, stack(clay.path(), 4));
    spoil(PloughRun.Spoil.DISCARD);

    sprint();

    assertThat(open(0, Y, 1)).isTrue();
    assertThat(open(0, Y + 1, 1)).isTrue();
    assertThat(bench.count(Id.minecraft("dirt"))).isZero();
    assertThat(bench.count(clay)).isGreaterThan(4);
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void spoilDiscardStillStopsWhenClayHasNoRoom() {
    learn(1);
    bench.world.set(0, Y, 1, "clay");
    bench.world.set(0, Y + 1, 1, "clay");
    fillPack();
    spoil(PloughRun.Spoil.DISCARD);

    sprint();

    assertThat(open(0, Y, 1)).isFalse();
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void noItemEntityIsSpawnedWhenTheRunDigs() {
    learn(3);
    bank(1, 3, "gravel");

    sprint();

    assertThat(open(0, Y, 1)).isTrue();
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void placedBlocksInTheFaceAreLeftInPlace() {
    learn(3);
    bank(1, 3, "dirt");
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(bench.world.blockAt(1, Y + 1, 1), bench.player);

      sprint();

      assertThat(open(0, Y, 1)).isTrue();
      assertThat(open(1, Y + 1, 1)).isFalse();
    } finally {
      store.uninstall();
    }
  }

  @Test
  void stairCutOnlyFromLevelTwoAndOnlyWhenLookingTwentyDegreesUp() {
    learn(1);
    bank(1, 3, "dirt");
    bench.player.moveTo(bench.player.location().withRotation(0F, -30F));
    sprint();
    assertThat(open(0, Y + 2, 1)).isFalse();
  }

  @Test
  void levelTwoLookingUpCutsARisingStair() {
    learn(2);
    bank(1, 3, "dirt");
    bench.player.moveTo(bench.player.location().withRotation(0F, -30F));

    sprint();

    assertThat(open(0, Y + 2, 1)).isTrue();
  }

  @Test
  void levelTwoLookingLevelCutsNoStair() {
    learn(2);
    bank(1, 3, "dirt");
    bench.player.moveTo(bench.player.location().withRotation(0F, -10F));

    sprint();

    assertThat(open(0, Y, 1)).isTrue();
    assertThat(open(0, Y + 2, 1)).isFalse();
  }
}
