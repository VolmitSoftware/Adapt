package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityCombustByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NetherBurnTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PairAbility<?> owner;
  private final NetherBurn.Watch watch = new NetherBurn.Watch();
  private final List<RootsTest.Mob> mobs = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    owner = RootsTest.owner(bench);
    bench.world.weather(false, false);
  }

  @AfterEach
  void stop() {
    for (RootsTest.Mob mob : mobs) {
      NetherBurn.clear(mob);
    }
    bench.close();
  }

  @Test
  void aFireImmuneBlazeTakesSearDamageEachSecondCreditedToTheSource() {
    RootsTest.Mob blaze = mob("blaze", 2D);

    assertThat(NetherBurn.sear(owner, blaze, 2D, 60, bench.player)).isTrue();

    assertThat(NetherBurn.burningOrSeared(blaze)).isTrue();
    assertThat(blaze.fireTicks()).isZero();
    bench.advance(20);
    assertThat(blaze.damageTaken()).isEqualTo(2D);
    assertThat(blaze.lastSource).isEqualTo(bench.player);
    bench.advance(40);
    assertThat(blaze.damageTaken()).isEqualTo(6D);
    assertThat(NetherBurn.state(blaze)).isNull();
    assertThat(NetherBurn.burningOrSeared(blaze)).isFalse();
  }

  @Test
  void aSecondSearKeepsTheHigherDpsAndRestartsTheTime() {
    RootsTest.Mob zombie = mob("zombie", 2D);
    NetherBurn.sear(owner, zombie, 3D, 40, bench.player);
    bench.advance(20);

    NetherBurn.sear(owner, zombie, 1D, 60, bench.player);

    NetherBurn.Sear state = NetherBurn.state(zombie);
    assertThat(state).isNotNull();
    assertThat(state.dps()).isEqualTo(3D);
    assertThat(state.ticksLeft()).isEqualTo(60);
    assertThat(state.scald()).isFalse();
    assertThat(state.source()).isEqualTo(bench.player.uuid());
  }

  @Test
  void waterPutsOutASearButNotAScald() {
    RootsTest.Mob seared = mob("zombie", 2D);
    RootsTest.Mob scalded = mob("drowned", 4D);
    seared.setInWater(true);
    scalded.setInWater(true);

    NetherBurn.sear(owner, seared, 2D, 60, bench.player);
    NetherBurn.scald(owner, scalded, 2D, 60, 1.5D, bench.player);
    bench.advance(20);

    assertThat(seared.damageTaken()).isZero();
    assertThat(NetherBurn.state(seared)).isNull();
    assertThat(scalded.damageTaken()).isEqualTo(3D);
    assertThat(NetherBurn.state(scalded)).isNotNull();
  }

  @Test
  void rainPutsOutASear() {
    RootsTest.Mob zombie = mob("zombie", 2D);
    bench.world.weather(true, false);

    NetherBurn.sear(owner, zombie, 2D, 60, bench.player);
    bench.advance(20);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(NetherBurn.state(zombie)).isNull();
  }

  @Test
  void theSourcesOwnPetIsRefused() {
    RootsTest.Mob wolf = mob("wolf", 2D);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());

    assertThat(NetherBurn.sear(owner, wolf, 2D, 60, bench.player)).isFalse();
    assertThat(NetherBurn.state(wolf)).isNull();
  }

  @Test
  void ignitedByFollowsTheLastFireAndClearsOnDeath() {
    RootsTest.Mob zombie = mob("zombie", 2D);
    FakePlayer other = bench.platform.player("Other", 3D, SignatureBench.Y, 0D);
    zombie.setFireTicks(80);

    watch.on(new EntityCombustByEntityEvent(zombie, other, 80));
    assertThat(NetherBurn.ignitedBy(zombie)).isEqualTo(other.uuid());

    NetherBurn.markIgnited(zombie, bench.player);
    assertThat(NetherBurn.ignitedBy(zombie)).isEqualTo(bench.player.uuid());

    watch.on(new EntityDeathEvent(zombie, null, null, null, DamageCause.FIRE, List.of(), 0));
    assertThat(NetherBurn.ignitedBy(zombie)).isNull();
  }

  @Test
  void ignitedByClearsWhenTheFireIsOut() {
    RootsTest.Mob zombie = mob("zombie", 2D);
    zombie.setFireTicks(20);
    NetherBurn.markIgnited(zombie, bench.player);

    zombie.setFireTicks(0);

    assertThat(NetherBurn.ignitedBy(zombie)).isNull();
  }

  private RootsTest.Mob mob(String type, double x) {
    RootsTest.Mob mob = RootsTest.Mob.at(bench.platform, type, x);
    mobs.add(mob);
    return mob;
  }
}
