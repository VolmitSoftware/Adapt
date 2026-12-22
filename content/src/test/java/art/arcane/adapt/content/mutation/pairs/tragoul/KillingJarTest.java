package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Chronos, second ability: Killing Jar drains what a Frozen Moment field holds and bursts across it. */
class KillingJarTest {
  private static final Id AMETHYST_SHARD = Id.minecraft("amethyst_shard");
  private static final int PULSE_TICKS = 25;

  @TempDir
  Path data;

  private ThornsHitsBench hits;
  private PlagueNova nova;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  private void learn(int level) {
    hits.bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    hits.learn(AbilitySlot.SECOND, level);
    hits.bench.upgrade("chronos", FrozenMoment.class, 1);
    hits.tide(1);
    nova = hits.bench.upgrade("tragoul", PlagueNova.class, 1);
  }

  /** A shard thrown at a block the way the player throws it, opening a field there. */
  private void throwShard(double x, double z) {
    hits.bench.player.setSneaking(true);
    hits.bench.player.holding(new FakeItem(AMETHYST_SHARD, 4));
    hits.bench.adapt.post(new PlayerInteractEvent(hits.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        hits.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    FakeProjectile shard = hits.bench.player.launched().getLast();
    shard.teleport(new Loc(hits.bench.world, x, 61D, z), TeleportCause.PLUGIN);
    hits.bench.world.set((int) Math.floor(x), 60, (int) Math.floor(z), "stone");
    hits.bench.adapt.post(new ProjectileHitEvent(shard, null, hits.bench.world.blockAt((int) Math.floor(x), 60,
        (int) Math.floor(z)), BlockFace.UP));
    hits.bench.player.setSneaking(false);
  }

  private void pulse() {
    hits.bench.advance(PULSE_TICKS);
  }

  @Test
  void aHeldMobBleedsIntoThePlayerEachSecondAtLevelOne() {
    learn(1);
    FakeLiving zombie = hits.zombie(6.5D);
    throwShard(0.5D, 6.5D);

    pulse();

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(1D - 1.0E-6D);
    assertThat(hits.bench.player.health()).isGreaterThanOrEqualTo(0D);
  }

  @Test
  void aHigherLevelDrainsMore() {
    learn(3);
    FakeLiving zombie = hits.zombie(6.5D);
    throwShard(0.5D, 6.5D);

    pulse();

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(2D - 1.0E-6D);
  }

  @Test
  void theDrainHealsThePlayer() {
    learn(1);
    hits.bench.player.setHealth(10D);
    FakeLiving zombie = hits.zombie(6.5D);
    throwShard(0.5D, 6.5D);

    pulse();

    assertThat(zombie.damageTaken()).isGreaterThan(0D);
    assertThat(hits.bench.player.health()).isGreaterThan(10D);
  }

  @Test
  void aMobOutsideTheFieldIsLeftAlone() {
    learn(1);
    FakeLiving stray = hits.zombie(60D);
    throwShard(0.5D, 6.5D);

    pulse();

    assertThat(stray.damageTaken()).isZero();
  }

  @Test
  void onlyTheMostMobsAreDrained() {
    learn(1);
    FakeLiving[] crowd = new FakeLiving[13];
    for (int i = 0; i < crowd.length; i++) {
      crowd[i] = hits.zombie(5D + (i * 0.4D));
    }
    throwShard(0.5D, 6.5D);

    pulse();

    int drained = 0;
    for (FakeLiving mob : crowd) {
      drained += mob.damageTaken() > 0D ? 1 : 0;
    }
    assertThat(drained).isEqualTo(10);
  }

  @Test
  void anotherPlayerInsideTheFieldIsNotDrained() {
    learn(1);
    FakeLiving rival = hits.bench.world.add(new FakePlayer("Rival",
        new Loc(hits.bench.world, 0.5D, 61D, 6.5D)));
    throwShard(0.5D, 6.5D);

    pulse();

    assertThat(rival.damageTaken()).isZero();
  }

  @Test
  void aMobThatDiesInTheFieldBurstsAcrossTheWholeField() {
    learn(1);
    FakeLiving dying = hits.zombie(6.5D);
    FakeLiving far = hits.zombie(6.5D + nova.getNovaRadius(1) + 2D);
    throwShard(0.5D, 6.5D);

    dying.setHealth(0D);
    hits.bench.adapt.post(new EntityDeathEvent(dying, hits.bench.player, hits.bench.player, hits.bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));
    hits.bench.advance(5);

    assertThat(far.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void aDeathOutsideTheFieldBurstsNothingWide() {
    learn(1);
    FakeLiving bystander = hits.zombie(6.5D);
    FakeLiving dying = hits.zombie(70D);
    throwShard(0.5D, 6.5D);
    hits.bench.advance(1);
    double base = bystander.damageTaken();

    dying.setHealth(0D);
    hits.bench.adapt.post(new EntityDeathEvent(dying, hits.bench.player, hits.bench.player, hits.bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));
    hits.bench.advance(5);

    assertThat(bystander.damageTaken()).isEqualTo(base);
  }

  @Test
  void withoutTheAbilityTheFieldDrainsNothing() {
    hits.bench.kit.mutate("tragoul", "chronos");
    hits.bench.upgrade("chronos", FrozenMoment.class, 1);
    FakeLiving zombie = hits.zombie(6.5D);
    throwShard(0.5D, 6.5D);

    pulse();

    assertThat(zombie.damageTaken()).isZero();
  }
}
