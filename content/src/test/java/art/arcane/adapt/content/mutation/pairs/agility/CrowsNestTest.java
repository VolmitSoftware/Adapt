package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Architect, third ability: Crow's Nest sets a perch at the top of an upward Air Dash. */
class CrowsNestTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final double APEX = SignatureBench.Y + 4.2D;
  private static final int PERCH = (int) Math.floor(APEX) - 1;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillArchitect.class));
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUpwardDashSetsAPerchAtTheTopAndRefillsTheAirCharges() {
    Skyrunner sky = learn(1);
    assertThat(bench.handler("agility", "architect", AbilitySlot.THIRD, CrowsNest.class)).isNotNull();

    dashUp(-60F);
    int afterDash = sky.charges.get(bench.player.uuid());
    apex();

    assertThat(bench.world.blockAt(0, PERCH, 0).type()).isEqualTo(STONE);
    assertThat(bench.placed(STONE, ring(1))).isZero();
    assertThat(sky.charges.get(bench.player.uuid())).isGreaterThan(afterDash);
    assertThat(bench.count(STONE)).isEqualTo(64);
  }

  @Test
  void theTopLevelSetsAThreeByThreePerch() {
    learn(3);

    dashUp(-60F);
    apex();

    assertThat(bench.placed(STONE, ring(1))).isEqualTo(8);
    assertThat(bench.world.blockAt(0, PERCH, 0).type()).isEqualTo(STONE);
  }

  @Test
  void onlyAnUpwardDashSetsAPerch() {
    learn(3);

    dashUp(-20F);
    apex();

    assertThat(bench.world.blockAt(0, PERCH, 0).isAir()).isTrue();
  }

  @Test
  void aPerchWithoutABlockInTheOffHandIsNotSet() {
    learn(3);
    bench.player.inventory().setOffHand(FakeItem.empty());

    dashUp(-60F);
    apex();

    assertThat(bench.world.blockAt(0, PERCH, 0).isAir()).isTrue();
  }

  @Test
  void aTemporaryPerchIsGoneAfterThirtySecondsAndDropsNothing() {
    learn(1);
    dashUp(-60F);
    apex();
    BlockRef perch = bench.world.blockAt(0, PERCH, 0);
    bench.advance(590);
    assertThat(perch.type()).isEqualTo(STONE);

    bench.advance(20);

    assertThat(perch.isAir()).isTrue();
    assertThat(bench.world.items()).isEmpty();
    assertThat(bench.count(STONE)).isEqualTo(64);
  }

  @Test
  void sneakingOnThePerchKeepsItPaidFromTheOffHand() {
    learn(3);
    dashUp(-60F);
    apex();
    land();

    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.advance(700);

    assertThat(bench.world.blockAt(0, PERCH, 0).type()).isEqualTo(STONE);
    assertThat(bench.placed(STONE, ring(1))).isEqualTo(8);
    assertThat(bench.count(STONE)).isEqualTo(64 - 9);
  }

  @Test
  void perchesAreSpacedByLevel() {
    learn(1);
    CrowsNest nest = bench.handler("agility", "architect", AbilitySlot.THIRD, CrowsNest.class);
    assertThat(bench.ready(nest)).isTrue();
    dashUp(-60F);
    apex();
    clearPerch();

    dashUp(-60F);
    apex();

    assertThat(bench.ready(nest)).isFalse();
    assertThat(bench.world.blockAt(0, PERCH, 0).isAir()).isTrue();
    assertThat(nest.cooldownMillis(1)).isEqualTo(8_000L);
    assertThat(nest.cooldownMillis(2)).isEqualTo(6_000L);
    assertThat(nest.cooldownMillis(3)).isEqualTo(4_000L);
  }

  private void dashUp(float pitch) {
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, 180F, pitch));
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
  }

  /** The rise slows and turns over: the first move that does not climb is the top. */
  private void apex() {
    Loc low = new Loc(bench.world, 0.5D, APEX - 0.4D, 0.5D, 180F, -60F);
    Loc top = low.withY(APEX);
    bench.player.setOnGround(false);
    bench.player.moveTo(top);
    bench.adapt.post(new PlayerMoveEvent(bench.player, low, top));
    Loc over = top.withY(APEX - 0.05D);
    bench.player.moveTo(over);
    bench.adapt.post(new PlayerMoveEvent(bench.player, top, over));
  }

  private void land() {
    Loc on = new Loc(bench.world, 0.5D, PERCH + 1D, 0.5D, 180F, 0F);
    bench.player.moveTo(on);
    bench.player.setOnGround(true);
  }

  private void clearPerch() {
    for (BlockRef cell : ring(1)) {
      cell.setType(Id.minecraft("air"), false);
    }
    bench.world.blockAt(0, PERCH, 0).setType(Id.minecraft("air"), false);
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, 180F, 0F));
    bench.player.setOnGround(true);
  }

  private List<BlockRef> ring(int radius) {
    List<BlockRef> cells = new ArrayList<>();
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        if (dx != 0 || dz != 0) {
          cells.add(bench.world.blockAt(dx, PERCH, dz));
        }
      }
    }
    return cells;
  }

  private Skyrunner learn(int level) {
    bench.ability("agility", "architect", AbilitySlot.THIRD, level);
    return AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
