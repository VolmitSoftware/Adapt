package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Crafting, first ability: Tailored Stride counts armor the wearer made a Masterwork. */
class TailoredStrideTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private CraftingMasterwork masterwork;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void onlyPiecesWithTheWearersMakerStampCount() {
    learn(1);
    ItemRef[] set = CraftingGear.wearSet(bench, masterwork, 3);
    CraftingGear.madeBy(set[2], UUID.randomUUID());

    assertThat(TailoredStride.pieces(bench.player)).isEqualTo(2);
    AgilityParents.move(bench);

    assertThat(ceilingShare()).isCloseTo(2 * 0.05D, within(1.0E-9D));
  }

  @Test
  void plainArmorAddsNothing() {
    learn(3);
    bench.player.inventory().setArmor(art.arcane.adapt.platform.entity.EquipmentSlot.CHEST,
        art.arcane.adapt.testkit.FakeItem.tool(Id.minecraft("iron_chestplate"), 240));

    AgilityParents.move(bench);

    assertThat(ceilingShare()).isZero();
    assertThat(capBonus()).isZero();
  }

  @Test
  void aLevelChangeScalesEveryContribution() {
    learn(1);
    CraftingGear.wearSet(bench, masterwork, 2);
    AgilityParents.move(bench);
    double first = ceilingShare();
    double plating = capBonus();

    learn(3);
    bench.advance(11);
    AgilityParents.move(bench);

    assertThat(first).isCloseTo(0.1D, within(1.0E-9D));
    assertThat(plating).isCloseTo(2D, within(1.0E-9D));
    assertThat(ceilingShare()).isCloseTo(0.2D, within(1.0E-9D));
    assertThat(capBonus()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aFullSetAddsAnAirChargeAndAFasterRamp() {
    learn(1);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    CraftingGear.wearSet(bench, masterwork, 3);
    bench.player.setOnGround(true);
    AgilityParents.move(bench);
    assertThat(ramp()).isNull();
    bench.advance(11);
    CraftingGear.wearSet(bench, masterwork, 4);
    bench.player.setOnGround(true);
    AgilityParents.move(bench);
    bench.player.setOnGround(false);
    AgilityParents.move(bench);

    assertThat(ramp()).isCloseTo(1.5D, within(1.0E-9D));
    Skyrunner sky = AgilityMoves.skyrunner();
    assertThat(AgilityMoves.airCharges(bench.player)).isEqualTo(sky.getMidAirCharges(1) + 1);
  }

  @Test
  void platingHoldsAfterSprintEnds() {
    learn(1);
    CraftingGear.wearSet(bench, masterwork, 1);
    bench.player.setSprinting(true);
    AgilityParents.move(bench);

    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, false));

    Map<?, ?> held = (Map<?, ?>) CraftingGear.field(AgilityMoves.armorUp(), "drainHeldUntil");
    Long until = (Long) held.get(bench.player.uuid());
    assertThat(until).isGreaterThan(System.currentTimeMillis() + 2_000L);
  }

  @Test
  void noPlatingHoldWithoutAMasterworkPiece() {
    learn(1);
    bench.player.setSprinting(true);
    AgilityParents.move(bench);

    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, false));

    Map<?, ?> held = (Map<?, ?>) CraftingGear.field(AgilityMoves.armorUp(), "drainHeldUntil");
    assertThat(held.get(bench.player.uuid())).isNull();
  }

  @Test
  void aReforgeByTheWearerWritesTheStamp() {
    learn(1);

    ItemRef piece = CraftingGear.forged(bench, masterwork, Id.minecraft("iron_chestplate"));

    assertThat(CraftingMasterwork.maker(piece)).isEqualTo(bench.player.uuid());
    assertThat(CraftingMasterwork.reserve(piece)).isPositive();
  }

  private double ceilingShare() {
    Map<?, ?> shares = (Map<?, ?>) CraftingGear.field(AgilityMoves.slipstream(), "ceilingBonuses");
    Map<?, ?> mine = (Map<?, ?>) shares.get(bench.player.uuid());
    return mine == null ? 0D : mine.values().stream().mapToDouble((Object v) -> (Double) v).sum();
  }

  private double capBonus() {
    Map<?, ?> caps = (Map<?, ?>) CraftingGear.field(AgilityMoves.armorUp(), "capBonuses");
    Map<?, ?> mine = (Map<?, ?>) caps.get(bench.player.uuid());
    return mine == null ? 0D : mine.values().stream().mapToDouble((Object v) -> (Double) v).sum();
  }

  private Double ramp() {
    Map<?, ?> rates = (Map<?, ?>) CraftingGear.field(AgilityMoves.slipstream(), "rampRates");
    Map<?, ?> mine = (Map<?, ?>) rates.get(bench.player.uuid());
    return mine == null || mine.isEmpty() ? null : (Double) mine.values().iterator().next();
  }

  private void learn(int level) {
    if (masterwork == null) {
      bench.ability("agility", "crafting", AbilitySlot.FIRST, level);
      masterwork = CraftingGear.masterwork(bench);
    } else {
      bench.kit.learn("agility", "crafting", AbilitySlot.FIRST, level);
    }
    AgilityParents.learn(bench, "agility", AgilityArmorUp.class, 1);
  }
}
