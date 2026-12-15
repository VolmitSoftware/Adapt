package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Stealth, first ability: Silent Hatchet lands Assassinate damage on an unaware mob. */
class SilentHatchetTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillStealth.class));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 5.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theReturnLineSaysOnOrOffInTheServerLanguage() {
    SilentHatchet hatchet = (SilentHatchet) axes.bench.ability("axes", "stealth", AbilitySlot.FIRST, 1).getSignature();
    StatLines first = new StatLines();
    StatLines second = new StatLines();

    hatchet.addSignatureStats(1, first);
    hatchet.addSignatureStats(2, second);

    assertThat(first.lines().get(1)).contains("+ Off§7");
    assertThat(second.lines().get(1)).contains("+ On§7");
  }

  @Test
  void aThrowIntoAMobFacingAwayLandsPartOfAnAssassination() {
    axes.bench.ability("axes", "stealth", AbilitySlot.FIRST, 1);

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.damageTaken()).isCloseTo(9D * 1.5D * 0.6D, within(1.0E-9D));
  }

  @Test
  void theTopLevelLandsTheWholeStrikeOnAMobThatCannotSeeYou() {
    axes.bench.ability("axes", "stealth", AbilitySlot.FIRST, 3);
    faceThePlayer();
    zombie.setLineOfSight(false);

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.damageTaken()).isCloseTo(9D * 1.5D, within(1.0E-9D));
  }

  @Test
  void aMobWatchingYouTakesNoExtra() {
    axes.bench.ability("axes", "stealth", AbilitySlot.FIRST, 3);
    faceThePlayer();

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void theSilentImpactStillDamagesAndPushesNearbyMobs() {
    axes.bench.ability("axes", "stealth", AbilitySlot.FIRST, 2);
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakeLiving nearby = MutationKit.zombie(axes.bench.world, 2.5D, 61D, 5.5D);
    var axe = axes.worldsplitterThrow();
    axe.teleport(zombie.location(), null);

    axes.land(axe, zombie);
    axes.bench.advance(4);

    assertThat(nearby.damageTaken()).isCloseTo(4.2D, within(1.0E-9D));
    assertThat(nearby.velocity().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aKillFromTheSecondLevelLetsWorldsplitterThrowAgainAtOnce() {
    axes.bench.ability("axes", "stealth", AbilitySlot.FIRST, 2);
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));

    axes.land(axes.worldsplitterThrow(), zombie);
    axes.kill(zombie);
    axes.bench.advance(2);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_axe"));
    assertThat(axes.worldsplitterThrow()).isNotNull();
  }

  @Test
  void aKillAtTheFirstLevelLeavesWorldsplitterCoolingDown() {
    axes.bench.ability("axes", "stealth", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));

    axes.land(axes.worldsplitterThrow(), zombie);
    axes.kill(zombie);
    axes.bench.advance(2);

    assertThat(axes.worldsplitterThrow()).isNull();
  }

  private void faceThePlayer() {
    Loc at = zombie.location();
    zombie.moveTo(new Loc(at.world(), at.x(), at.y(), at.z(), 180F, 0F));
  }
}
