package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.doReturn;

class HellforgeTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private NetherGolems golems;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillGolemancy.class, "golemancy");
    golems = new NetherGolems(nether);
  }

  @AfterEach
  void stop() {
    golems.close();
    nether.close();
  }

  @Test
  void aGolemTakesNoLavaFireOrMagmaDamageWhileYouAreCold() {
    nether.learn(AbilitySlot.FIRST, 1, Hellforge.class);
    NetherMob golem = golems.golem(3D);
    golem.setFireTicks(80);

    assertThat(damage(golem, DamageCause.LAVA, "lava", 4D).isCancelled()).isTrue();
    assertThat(damage(golem, DamageCause.FIRE_TICK, "on_fire", 1D).isCancelled()).isTrue();
    assertThat(damage(golem, DamageCause.HOT_FLOOR, "hot_floor", 1D).isCancelled()).isTrue();
    assertThat(golem.fireTicks()).isZero();
  }

  @Test
  void aGolemAcrossALavaLakeReachesYouWithinASecond() {
    golems.floor();
    NetherMob golem = golems.stranded(20D);
    nether.learn(AbilitySlot.FIRST, 1, Hellforge.class);

    nether.bench.advance(25);

    assertThat(golem.location().distance(nether.bench.player.location())).isLessThanOrEqualTo(3D);
  }

  @Test
  void aGolemInLavaFloatsBesideAnOwnerInLava() {
    golems.floor();
    NetherMob golem = golems.golem(2D);
    doReturn(true).when(golem).isInLava();
    nether.learn(AbilitySlot.FIRST, 1, Hellforge.class);
    golem.setVelocity(golem.velocity().withY(-0.5D));

    nether.bench.advance(25);

    assertThat(golem.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void guardingAndWorkingGolemsStayWhereTheyAre() {
    golems.floor();
    NetherMob guard = golems.golem(20D, GolemMode.STAY);
    NetherMob worker = golems.golem(22D, GolemMode.WORK);
    nether.learn(AbilitySlot.FIRST, 1, Hellforge.class);
    nether.bench.advance(25);

    assertThat(guard.location().x()).isEqualTo(20D);
    assertThat(worker.location().x()).isEqualTo(22D);
  }

  @Test
  void aGhastFireballDealsTheReducedShareAndALevelChangeScalesIt() {
    NetherMob golem = golems.golem(3D);
    nether.learn(AbilitySlot.FIRST, 1, Hellforge.class);
    FakeProjectile fireball = nether.fireball(nether.bench.player.location());

    EntityDamageByEntityEvent first = nether.blast(fireball, golem, 10D);
    nether.learn(AbilitySlot.FIRST, 3, Hellforge.class);
    EntityDamageByEntityEvent third = nether.blast(fireball, golem, 10D);

    assertThat(first.damage()).isCloseTo(5D, within(1.0E-9D));
    assertThat(third.damage()).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void meleeAndAStrangersGolemAreLeftAlone() {
    nether.learn(AbilitySlot.FIRST, 3, Hellforge.class);
    NetherMob golem = golems.golem(3D);
    FakeLiving zombie = nether.zombie(4D, 0.5D);
    NetherMob stranger = nether.bench.world.add(new NetherMob(Id.minecraft("iron_golem"),
        new Loc(nether.bench.world, 5D, SignatureBench.Y, 0.5D)));

    EntityDamageByEntityEvent melee = nether.bench.adapt.post(new EntityDamageByEntityEvent(golem, zombie, zombie,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 7D, false, FinalDamage.IDENTITY));

    assertThat(melee.damage()).isEqualTo(7D);
    assertThat(damage(stranger, DamageCause.LAVA, "lava", 4D).isCancelled()).isFalse();
    assertThat(nether.blast(nether.fireball(nether.bench.player.location()), stranger, 10D).damage()).isEqualTo(10D);
  }

  private EntityDamageEvent damage(NetherMob golem, DamageCause cause, String type, double amount) {
    return nether.bench.adapt.post(new EntityDamageEvent(golem, cause, Id.minecraft(type), amount, FinalDamage.IDENTITY));
  }
}
