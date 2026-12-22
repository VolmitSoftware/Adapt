package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Agility leading Pickaxe, third ability: Tunnel Runner holds the run through natural breaks and speeds the dig. */
class TunnelRunnerTest {
  private static final int Y = SignatureBench.Y;
  private static final long HOLD = 3_000L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private TunnelRunner ability;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillPickaxes.class));
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNaturalBlockBreakHoldsTheRunForThreeSeconds() throws ReflectiveOperationException {
    learn(1);
    long before = System.currentTimeMillis();

    bench.breakBlock(stone(0, 2));

    long until = heldUntil();
    assertThat(until).isBetween(before + HOLD, System.currentTimeMillis() + HOLD);
  }

  @Test
  void aPlacedBlockHoldsNothing() throws ReflectiveOperationException {
    learn(1);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      bench.breakBlock(stone(0, 2));
    }

    assertThat(heldUntil()).isZero();
    assertThat(bench.player.modifier(Attributes.BLOCK_BREAK_SPEED, key())).isNull();
  }

  @Test
  void aBreakWithoutAPickaxeHoldsNothing() throws ReflectiveOperationException {
    learn(1);
    bench.player.holding(FakeItem.empty());

    bench.breakBlock(stone(0, 2));

    assertThat(heldUntil()).isZero();
  }

  @Test
  void breakSpeedRisesByTheLevelShareOfTheRunBonus() {
    learn(1);
    AgilityParents.topSpeed(bench);
    double bonus = AgilityMoves.runBonus(bench.player);

    bench.breakBlock(stone(0, 2));

    AttributeMod speed = bench.player.modifier(Attributes.BLOCK_BREAK_SPEED, key());
    assertThat(bonus).isGreaterThan(0D);
    assertThat(speed.amount()).isCloseTo(0.5D * bonus, within(1.0E-9D));
  }

  @Test
  void theTopLevelDigsTwiceAsFastAtTopSpeed() {
    learn(3);
    AgilityParents.topSpeed(bench);
    double bonus = AgilityMoves.runBonus(bench.player);

    bench.breakBlock(stone(0, 2));

    AttributeMod speed = bench.player.modifier(Attributes.BLOCK_BREAK_SPEED, key());
    assertThat(speed.amount()).isCloseTo(bonus, within(1.0E-9D));
  }

  @Test
  void standingStillGivesNoSpeed() {
    learn(3);

    bench.breakBlock(stone(0, 2));

    assertThat(bench.player.modifier(Attributes.BLOCK_BREAK_SPEED, key())).isNull();
  }

  private BlockRef stone(int x, int z) {
    return bench.world.set(x, Y, z, "stone").blockAt(x, Y, z);
  }

  private Id key() {
    return AdaptAttributeService.get().modifierKey(ability.getId().toString(), "tunnel_runner");
  }

  /** The millisecond Slipstream holds the run until for the player, 0 when none. */
  private long heldUntil() throws ReflectiveOperationException {
    Slipstream stream = AgilityMoves.slipstream();
    Field field = Slipstream.class.getDeclaredField("heldUntil");
    field.setAccessible(true);
    Map<?, ?> held = (Map<?, ?>) field.get(stream);
    Object until = held.get((UUID) bench.player.uuid());
    return until == null ? 0L : (Long) until;
  }

  private void learn(int level) {
    bench.ability("agility", "pickaxe", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    ability = bench.handler("agility", "pickaxe", AbilitySlot.THIRD, TunnelRunner.class);
  }
}
