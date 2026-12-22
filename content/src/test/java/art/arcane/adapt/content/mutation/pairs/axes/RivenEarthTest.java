package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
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

/** Axes leading Excavation, third ability: Riven Earth splits soft ground in a line that launches and shreds what it crosses. */
class RivenEarthTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillExcavation.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.player.teleport(new Loc(axes.bench.world, 0.5D, 61D, 0.5D, 0F, 0F), null);
    for (int x = -4; x <= 4; x++) {
      for (int z = -2; z <= 30; z++) {
        axes.bench.world.set(x, 60, z, "sand");
      }
    }
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theLineHitsEveryCreatureWithinOneAndAHalfBlocksForTheLevelDamage() {
    ability(1);
    FakeLiving on = mob(0.5D, 5.5D);
    FakeLiving beside = mob(1.8D, 7.5D);
    FakeLiving wide = mob(3.5D, 6.5D);

    click(0, 0);
    axes.bench.advance(20);

    assertThat(on.damageTaken()).isEqualTo(6D);
    assertThat(beside.damageTaken()).isEqualTo(6D);
    assertThat(wide.damageTaken()).isZero();
  }

  @Test
  void eachCreatureIsLaunchedAndTakesOneSunderStack() {
    ability(1);
    FakeLiving on = mob(0.5D, 5.5D);

    click(0, 0);
    axes.bench.advance(20);

    assertThat(on.velocity().y()).isPositive();
    assertThat(AxesKit.sunderStacks(axes.bench.player, on)).isEqualTo(1);
  }

  @Test
  void aHigherLevelRunsFartherAndHitsHarder() {
    ability(3);
    FakeLiving far = mob(0.5D, 16.5D);

    click(0, 0);
    axes.bench.advance(30);

    assertThat(far.damageTaken()).isEqualTo(10D);
  }

  @Test
  void theFirstLevelFissureStopsAtTenBlocks() {
    ability(1);
    FakeLiving past = mob(0.5D, 13.5D);

    click(0, 0);
    axes.bench.advance(30);

    assertThat(past.damageTaken()).isZero();
  }

  @Test
  void theLineEndsAtTheFirstBlockThatIsNotSoft() {
    ability(3);
    for (int x = -4; x <= 4; x++) {
      axes.bench.world.set(x, 60, 8, "stone");
    }
    FakeLiving before = mob(0.5D, 6.5D);
    FakeLiving after = mob(0.5D, 10.5D);

    click(0, 0);
    axes.bench.advance(30);

    assertThat(before.damageTaken()).isEqualTo(10D);
    assertThat(after.damageTaken()).isZero();
  }

  @Test
  void aCreatureIsStruckOnlyOnce() {
    ability(1);
    FakeLiving on = mob(0.5D, 5.5D);

    click(0, 0);
    axes.bench.advance(30);

    assertThat(on.damageTaken()).isEqualTo(6D);
  }

  @Test
  void noBlockIsChanged() {
    ability(1);

    click(0, 0);
    axes.bench.advance(30);

    for (int z = 0; z <= 12; z++) {
      assertThat(axes.bench.world.blockAt(0, 60, z).type()).isEqualTo(Id.minecraft("sand"));
      assertThat(axes.bench.world.blockAt(0, 61, z).isAir()).isTrue();
    }
  }

  @Test
  void aLogOrStoneClickStartsNothing() {
    ability(1);
    axes.bench.world.set(0, 60, 0, "oak_log");
    FakeLiving on = mob(0.5D, 5.5D);

    click(0, 0);
    axes.bench.advance(20);
    assertThat(on.damageTaken()).isZero();

    axes.bench.world.set(0, 60, 0, "stone");
    click(0, 0);
    axes.bench.advance(20);
    assertThat(on.damageTaken()).isZero();
  }

  @Test
  void theCooldownIsTenEightAndSixSeconds() {
    RivenEarth first = handler(1);
    assertThat(first.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(first.cooldownMillis(2)).isEqualTo(8_000L);
    assertThat(first.cooldownMillis(3)).isEqualTo(6_000L);
  }

  @Test
  void aSecondClickWaitsOutTheCooldown() throws ReflectiveOperationException {
    ability(1);
    FakeLiving on = mob(0.5D, 5.5D);
    click(0, 0);
    axes.bench.advance(20);
    assertThat(on.damageTaken()).isEqualTo(6D);
    FakeLiving again = mob(0.5D, 6.5D);

    click(0, 0);
    axes.bench.advance(20);
    assertThat(again.damageTaken()).isZero();

    ThrownWallTest.clearCooldowns(axes.bench.player);
    click(0, 0);
    axes.bench.advance(20);
    assertThat(again.damageTaken()).isEqualTo(6D);
  }

  @Test
  void aNamedCreatureIsSkipped() {
    ability(1);
    FakeLiving named = mob(0.5D, 6.5D);
    named.setCustomName("Rex", true);

    click(0, 0);
    axes.bench.advance(20);

    assertThat(named.damageTaken()).isZero();
  }

  @Test
  void withoutTheAbilityTheClickDoesNothing() {
    axes.bench.kit.mutate("axes", "excavation");
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving on = mob(0.5D, 5.5D);

    click(0, 0);
    axes.bench.advance(20);

    assertThat(on.damageTaken()).isZero();
  }

  @Test
  void theFissurePlaysItsOwnCueAlongTheLook() {
    ability(1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_RIVEN_EARTH);

    click(0, 0);

    assertThat(cues).hasSize(1);
    assertThat(cues.get(0).args().integer("length", 0)).isEqualTo(10);
    assertThat(cues.get(0).args().vector("direction", Vec3.ZERO).z()).isEqualTo(1D);
  }

  private void ability(int level) {
    axes.bench.ability("axes", "excavation", AbilitySlot.THIRD, level);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  private RivenEarth handler(int level) {
    ability(level);
    return axes.bench.handler("axes", "excavation", AbilitySlot.THIRD, RivenEarth.class);
  }

  private FakeLiving mob(double x, double z) {
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, x, 61D, z);
    zombie.setOnGround(true);
    return zombie;
  }

  /** Right-clicks the top face of the sand at {@code x, z} with the axe. */
  private void click(int x, int z) {
    BlockRef block = axes.bench.world.blockAt(x, 60, z);
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        axes.bench.player.inventory().mainHand(), block, BlockFace.UP, new Vec3(x + 0.5D, 61D, z + 0.5D), UseResult.DEFAULT,
        UseResult.DEFAULT));
  }
}
