package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Nether leading Axes, second ability: Hellfire Axe leaves burning ground where a Worldsplitter throw lands. */
class HellfireAxeTest {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final double FAR = 12.5D;

  @TempDir
  Path data;

  private NetherBench nether;
  private Worldsplitter splitter;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAxes.class, "axes");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aThrowOpensAFieldAtTheImpact() {
    learn(3);
    FakeLiving outsideTheSmash = nether.zombie(5.5D, FAR);

    land(FAR);
    double afterSmash = outsideTheSmash.damageTaken();
    nether.bench.advance(40);

    assertThat(outsideTheSmash.damageTaken()).isGreaterThan(afterSmash);
    assertThat(nether.bench.world.blockAt(5, (int) SignatureBench.Y, 12).type()).isNotEqualTo(Id.minecraft("fire"));
  }

  @Test
  void theFieldsReachAndDamageScaleWithLevel() {
    learn(1);
    FakeLiving zombie = nether.zombie(5.5D, FAR);

    land(FAR);
    double afterSmash = zombie.damageTaken();
    nether.bench.advance(40);

    assertThat(zombie.damageTaken()).isEqualTo(afterSmash);
    assertThat(window(1)).isLessThan(window(3));
  }

  @Test
  void aSecondThrowPutsTheFirstFieldOut() {
    learn(3);
    FakeLiving first = nether.zombie(5.5D, FAR);

    land(FAR);
    splitter.clearCooldown(nether.bench.player);
    land(-FAR);
    double afterSecond = first.damageTaken();
    nether.bench.advance(40);

    assertThat(first.damageTaken()).isEqualTo(afterSecond);
  }

  @Test
  void aCreatureInTwoFieldsTakesDamageFromOne() {
    HellfireAxe ability = learn(3);
    FakeLiving zombie = nether.zombie(5.5D, FAR);

    land(FAR);
    nether.bench.advance(10);
    double single = sample(zombie);
    NetherKit.searField(ability, nether.bench.player, "test_overlap", new NetherKit.Disc(impact(FAR), 6D), 4D, 100, 10,
        (LivingRef living) -> true);
    double doubled = sample(zombie);

    assertThat(single).isPositive();
    assertThat(doubled).isLessThanOrEqualTo(single);
  }

  @Test
  void theReturningAxeSearsWhatItPasses() {
    learn(1);
    FakeLiving onThePath = nether.zombie(0.5D, 3.5D);

    land(FAR);

    assertThat(NetherBurn.state(onThePath)).isNotNull();
    assertThat(NetherBurn.state(onThePath).ticksLeft()).isLessThanOrEqualTo(60);
  }

  @Test
  void withoutTheMutationAThrowLeavesNoField() {
    nether.mutateOnly();
    splitter = nether.bench.upgrade("axes", Worldsplitter.class, 1);
    FakeLiving zombie = nether.zombie(5.5D, FAR);

    land(FAR);
    double afterSmash = zombie.damageTaken();
    nether.bench.advance(40);

    assertThat(zombie.damageTaken()).isEqualTo(afterSmash);
  }

  /** Field damage a zombie standing in a level's field takes over 40 ticks, on a fresh bench. */
  private double window(int level) {
    nether.close();
    nether = new NetherBench(data.resolve("level" + level), SkillAxes.class, "axes");
    learn(level);
    FakeLiving zombie = nether.zombie(0.5D, FAR + 3.5D);
    land(FAR);
    double before = zombie.damageTaken();
    nether.bench.advance(40);
    return zombie.damageTaken() - before;
  }

  private double sample(FakeLiving zombie) {
    double before = zombie.damageTaken();
    nether.bench.advance(20);
    return zombie.damageTaken() - before;
  }

  private HellfireAxe learn(int level) {
    HellfireAxe ability = nether.learn(AbilitySlot.SECOND, level, HellfireAxe.class);
    splitter = nether.bench.upgrade("axes", Worldsplitter.class, 1);
    return ability;
  }

  private Loc impact(double z) {
    return new Loc(nether.bench.world, 0.5D, SignatureBench.Y, z);
  }

  /** Throws the held axe with Worldsplitter and lands it on the ground {@code z} blocks out, letting it come back. */
  private void land(double z) {
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));
    nether.bench.adapt.post(new PlayerInteractEvent(nether.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        nether.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    ProjectileRef axe = null;
    for (EntityRef entity : nether.bench.world.entities()) {
      if (entity instanceof ProjectileRef projectile && projectile.isValid() && SNOWBALL.equals(projectile.type())) {
        axe = projectile;
      }
    }
    assertThat(axe).as("thrown axe").isNotNull();
    axe.teleport(impact(z), TeleportCause.PLUGIN);
    nether.bench.adapt.post(new ProjectileHitEvent(axe, null,
        nether.bench.world.blockAt(0, (int) SignatureBench.Y - 1, (int) Math.floor(z)), BlockFace.UP));
    nether.bench.advance(6);
  }
}
