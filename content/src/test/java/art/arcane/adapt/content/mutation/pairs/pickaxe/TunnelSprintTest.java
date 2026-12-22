package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Pickaxes leading Agility, second ability: Tunnel Sprint breaks a 1 by 2 tunnel ahead of a sprinting miner. */
class TunnelSprintTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");
  private static final Id RAW_IRON = Id.minecraft("raw_iron");
  private static final Id IRON_INGOT = Id.minecraft("iron_ingot");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pickaxe;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAgility.class));
    bench.kit.mutate("pickaxe", "agility");
    pickaxe = PickaxeKit.pickaxe(bench);
    bench.upgrade("agility", Slipstream.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.kit.learn("pickaxe", "agility", AbilitySlot.SECOND, level);
  }

  /** A 1 by 2 rock tunnel face running south from z 1 to z {@code length}. */
  private void face(int length, String block) {
    for (int z = 1; z <= length; z++) {
      bench.world.set(0, Y, z, block);
      bench.world.set(0, Y + 1, z, block);
    }
  }

  private BlockRef at(int z, int up) {
    return bench.world.blockAt(0, Y + up, z);
  }

  private void forward(boolean held) {
    bench.adapt.post(new PlayerInputEvent(bench.player, new PlayerInput(held, false, false, false, false, false, held)));
  }

  /** Sprints one small step south with forward held, which starts the run. */
  private void sprint() {
    bench.player.setSprinting(true);
    forward(true);
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at.add(0D, 0D, 0.01D)));
  }

  private int broken(int length) {
    int broken = 0;
    for (int z = 1; z <= length; z++) {
      broken += (at(z, 0).isAir() ? 1 : 0) + (at(z, 1).isAir() ? 1 : 0);
    }
    return broken;
  }

  @Test
  void clearsTwoColumnsAheadWithoutPing() {
    learn(3);
    face(6, "stone");

    sprint();
    bench.advance(30);

    assertThat(broken(2)).isEqualTo(4);
    assertThat(at(3, 0).type()).isEqualTo(STONE);
  }

  @Test
  void pingAddsAColumnPerHundredMillisUpToFour() {
    learn(3);
    face(6, "stone");
    bench.player.pingMillis(250);

    sprint();
    bench.advance(40);

    assertThat(broken(4)).isEqualTo(8);
    assertThat(at(5, 0).type()).isEqualTo(STONE);
    assertThat(TunnelSprint.lookahead(1_000, 2, 4)).isEqualTo(4);
    assertThat(TunnelSprint.lookahead(120, 2, 4)).isEqualTo(3);
  }

  @Test
  void levelOneBreaksTwelveBlocksASecondAtMost() {
    learn(1);
    face(4, "stone");
    bench.player.pingMillis(500);

    sprint();
    bench.advance(10);

    assertThat(broken(4)).isBetween(5, 6);
  }

  @Test
  void levelThreeBreaksTwentyBlocksASecondAtMost() {
    learn(3);
    face(8, "stone");
    bench.player.pingMillis(500);

    sprint();
    bench.advance(6);

    assertThat(broken(4)).isBetween(5, 6);
  }

  @Test
  void deepslateCostsDoubleAndHoldsTheRunSpeed() {
    learn(1);
    face(4, "deepslate");
    bench.player.pingMillis(500);
    double speed = bench.player.attributeValue(Attributes.MOVEMENT_SPEED);

    sprint();
    bench.advance(6);

    assertThat(broken(4)).isPositive().isLessThanOrEqualTo(2);
    assertThat(bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isLessThan(speed);
    assertThat(TunnelSprint.speedHold(12D, 2, 5.6D)).isCloseTo(3D / 5.6D - 1D, within(1.0E-9));

    bench.advance(60);
    assertThat(bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isGreaterThanOrEqualTo(speed);
  }

  @Test
  void aSprintDropInsideTheGraceKeepsTheRun() {
    learn(1);
    face(4, "deepslate");
    bench.player.pingMillis(500);
    sprint();
    bench.advance(2);

    bench.player.setSprinting(false);
    bench.advance(1);

    assertThat(bench.player.isSprinting()).isTrue();
    bench.advance(60);
    assertThat(broken(4)).isEqualTo(8);
  }

  @Test
  void lettingGoOfForwardEndsTheRunAfterTheGrace() {
    learn(1);
    face(4, "deepslate");
    bench.player.pingMillis(500);
    sprint();
    forward(false);

    bench.advance(60);

    assertThat(broken(4)).isPositive().isLessThan(8);
  }

  @Test
  void aPlacedBlockStopsTheRunner() {
    learn(3);
    face(2, "stone");

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      sprint();
      bench.advance(20);
    }

    assertThat(broken(2)).isZero();
  }

  @Test
  void obsidianStopsTheRunner() {
    learn(3);
    face(2, "stone");
    bench.world.set(0, Y, 1, "obsidian");

    sprint();
    bench.advance(20);

    assertThat(at(1, 0).type()).isEqualTo(Id.minecraft("obsidian"));
    assertThat(at(2, 0).type()).isEqualTo(STONE);
    assertThat(at(2, 1).type()).isEqualTo(STONE);
  }

  @Test
  void aBlockTouchingFluidIsSkippedAndEndsTheRun() {
    learn(3);
    face(2, "stone");
    bench.world.set(0, Y + 2, 1, "water");

    sprint();
    bench.advance(20);

    assertThat(at(1, 1).type()).isEqualTo(STONE);
    assertThat(at(2, 0).type()).isEqualTo(STONE);
    assertThat(at(2, 1).type()).isEqualTo(STONE);
  }

  @Test
  void aPathOreDropsAndLeavesItsVeinToMotherlodeNot() {
    learn(3);
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    bench.world.drops(Id.minecraft("iron_ore"), List.of(new FakeItem(RAW_IRON, 1)));
    face(2, "stone");
    bench.world.set(0, Y, 1, "iron_ore");
    bench.world.set(1, Y, 1, "iron_ore");
    bench.world.set(1, Y, 2, "iron_ore");

    sprint();
    bench.advance(20);

    assertThat(at(1, 0).isAir()).isTrue();
    assertThat(bench.count(RAW_IRON) + bench.count(IRON_INGOT)).isEqualTo(1);
    assertThat(bench.world.blockAt(1, Y, 1).type()).isEqualTo(Id.minecraft("iron_ore"));
    assertThat(bench.world.blockAt(1, Y, 2).type()).isEqualTo(Id.minecraft("iron_ore"));
  }

  @Test
  void theRestOfAPathOreVeinGlowsForTenSeconds() {
    PickaxeDisplays displays = PickaxeDisplays.install();
    learn(3);
    face(2, "stone");
    bench.world.set(0, Y, 1, "iron_ore");
    bench.world.set(1, Y, 1, "iron_ore");

    sprint();
    bench.advance(20);

    assertThat(displays.shown).singleElement().satisfies((PickaxeDisplays.Shown shown) -> {
      assertThat(shown.key()).isEqualTo("ore-1:" + Y + ":1");
      assertThat(shown.durationTicks()).isEqualTo(200);
    });
  }

  @Test
  void eachBlockCostsDurabilityAndDeepslateCostsTwo() {
    learn(3);
    face(1, "stone");
    bench.world.set(0, Y + 1, 1, "deepslate");

    sprint();
    bench.advance(20);

    assertThat(broken(1)).isEqualTo(2);
    assertThat(pickaxe.damage()).isEqualTo(3);
  }

  @Test
  void slipstreamRaisesTheRateByAtMostHalf() {
    assertThat(TunnelSprint.boostedRate(12D, 0.2D, 0.5D)).isCloseTo(14.4D, within(1.0E-9));
    assertThat(TunnelSprint.boostedRate(12D, 3D, 0.5D)).isCloseTo(18D, within(1.0E-9));
    assertThat(TunnelSprint.boostedRate(12D, 0D, 0.5D)).isEqualTo(12D);
  }

  @Test
  void nothingBreaksWithoutAPickaxeOrWithoutSprint() {
    learn(3);
    face(2, "stone");
    bench.player.holding(FakeItem.of("stick"));
    sprint();
    bench.advance(20);
    assertThat(broken(2)).isZero();

    PickaxeKit.pickaxe(bench);
    forward(true);
    Loc at = bench.player.location();
    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at.add(0D, 0D, 0.01D)));
    bench.advance(20);
    assertThat(broken(2)).isZero();
  }

  @Test
  void theBreakSendsTheTunnelCue() {
    learn(3);
    face(2, "stone");
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_TUNNEL_SPRINT);

    sprint();
    bench.advance(20);

    assertThat(cues).isNotEmpty();
    assertThat(cues.getFirst().args().id("block", null)).isEqualTo(STONE);
  }
}
