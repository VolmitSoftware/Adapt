package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Agility, third ability: Running Count turns agility moves into Unbroken Combo stacks. */
class RunningCountTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnbrokenCombo combo;
  private FakeLiving skeleton;
  private final List<AdaptEffectEvent> cues = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillAgility.class));
    bench.player.holding(FakeItem.empty());
    skeleton = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && RunningCount.CUE.equals(event.cue())) {
        cues.add(event);
      }
    });
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAirDashAddsOneStack() {
    learn(1, 1);

    takeOff();
    dash();

    assertThat(stacks()).isEqualTo(1);
    assertThat(cues).hasSize(1);
    assertThat(cues.get(0).args().integer("stacks", 0)).isEqualTo(1);
  }

  @Test
  void aDodgedArrowAddsTwoStacks() {
    learn(1, 1);

    shot();

    assertThat(stacks()).isEqualTo(2);
  }

  @Test
  void movesStopThreeBelowTheComboMaximum() {
    learn(3, 1);
    assertThat(combo.getMaxStacks(1)).isEqualTo(6);

    shot();
    bench.advance(10);
    shot();

    assertThat(stacks()).isEqualTo(3);
  }

  @Test
  void theTopLevelBuildsSevenStacks() {
    learn(3, 3);
    for (int dodge = 0; dodge < 5; dodge++) {
      shot();
      bench.advance(6);
    }

    assertThat(stacks()).isEqualTo(7);
  }

  @Test
  void theFirstLevelStopsAtThree() {
    learn(1, 3);
    for (int dodge = 0; dodge < 5; dodge++) {
      shot();
      bench.advance(10);
    }

    assertThat(stacks()).isEqualTo(3);
  }

  @Test
  void aMoveAtTheCapStillRestartsTheWindow() {
    learn(1, 3);
    shot();
    bench.advance(10);
    shot();
    bench.advance(10);

    shot();

    assertThat(stacks()).isEqualTo(3);
    assertThat(cues).hasSize(3);
  }

  @Test
  void movesInsideTheIntervalAddNothing() {
    learn(1, 3);
    shot();
    bench.advance(9);
    shot();
    assertThat(stacks()).isEqualTo(2);

    bench.advance(1);
    shot();

    assertThat(stacks()).isEqualTo(3);
  }

  @Test
  void nothingCountsWithoutAFoeInTwelveBlocks() {
    learn(3, 3);
    skeleton.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 14.5D));
    FakeLiving cow = bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D)));

    shot();
    takeOff();
    dash();

    assertThat(cow.isValid()).isTrue();
    assertThat(stacks()).isZero();
    assertThat(cues).isEmpty();
  }

  @Test
  void aMoveOnTheSpotAddsNothingUntilThePlayerCoversGround() {
    learn(3, 3);
    takeOff();
    dash();
    bench.advance(10);
    land();
    takeOff();
    dash();
    assertThat(stacks()).isEqualTo(1);

    bench.advance(10);
    land();
    bench.player.moveTo(bench.player.location().add(2.5D, 0D, 0D));
    takeOff();
    dash();

    assertThat(stacks()).isEqualTo(2);
  }

  @Test
  void aToolHitStillDropsTheCombo() {
    learn(3, 3);
    shot();
    assertThat(stacks()).isEqualTo(2);

    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.kit.hit(bench.player, skeleton, 1D, false);

    assertThat(stacks()).isZero();
  }

  private void learn(int level, int comboLevel) {
    bench.ability("unarmed", "agility", AbilitySlot.THIRD, level);
    combo = bench.upgrade("unarmed", UnbrokenCombo.class, comboLevel);
    bench.upgrade("agility", Skyrunner.class, 3);
    Untouchable untouchable = bench.upgrade("agility", Untouchable.class, 1);
    try {
      Object config = untouchable.getConfig();
      Field base = config.getClass().getDeclaredField("dodgeChanceBase");
      Field perLevel = config.getClass().getDeclaredField("dodgeChancePerLevel");
      base.setAccessible(true);
      perLevel.setAccessible(true);
      base.set(config, 1D);
      perLevel.set(config, 0D);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  private int stacks() {
    return combo.stacks(bench.player);
  }

  /** An arrow from the skeleton at the sprinting player, which Untouchable sidesteps. */
  private void shot() {
    bench.player.setSprinting(true);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.location()));
    arrow.setShooter(skeleton);
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, skeleton, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
  }

  /** A Skyrunner air dash; its move callback lands on the next tick. */
  private void dash() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.advance(1);
  }

  private void takeOff() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    move();
    bench.player.setOnGround(false);
    move();
  }

  private void land() {
    bench.player.setOnGround(true);
    move();
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }
}
