package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Unarmed, second ability: a rewind takes the mob you hold, or the enemy you just punched, with you. */
class RecallGripTest {
  private static final double FIGHT_X = 10.5D;
  private static final double MOB_X = 11.5D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench recall;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillUnarmed.class));
    recall = new RecallKitBench(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theGrappledMobComesBackToTheMark() {
    learn(1);
    assertThat(bench.handler("chronos", "unarmed", AbilitySlot.SECOND, RecallGrip.class)).isNotNull();
    FakeLiving zombie = grabbed(MutationKit.zombie(bench.world, MOB_X, SignatureBench.Y, 0.5D));

    recall.recall();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
    assertThat(zombie.location().distance(bench.player.location())).isLessThan(2D);
  }

  @Test
  void aMobTooBigForTheLevelStaysBehind() {
    learn(1);
    FakeLiving giant = grabbed(bench.world.add(new Giant(new Loc(bench.world, MOB_X, SignatureBench.Y, 0.5D))));

    recall.recall();

    assertThat(giant.location().x()).isEqualTo(MOB_X);
  }

  @Test
  void theTopLevelCarriesTheBigMobToo() {
    learn(3);
    FakeLiving giant = grabbed(bench.world.add(new Giant(new Loc(bench.world, MOB_X, SignatureBench.Y, 0.5D))));

    recall.recall();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
    assertThat(giant.location().distance(bench.player.location())).isLessThan(2D);
  }

  @Test
  void theEnemyYouJustPunchedComesBackOnAManualRewind() {
    learn(1);
    FakeLiving zombie = punched(MutationKit.zombie(bench.world, MOB_X, SignatureBench.Y, 0.5D));

    recall.recall();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
    assertThat(zombie.location().distance(bench.player.location())).isLessThan(2D);
  }

  @Test
  void theDeathSaveLeavesThePunchedMobBehind() {
    learn(1);
    FakeLiving zombie = punched(MutationKit.zombie(bench.world, MOB_X, SignatureBench.Y, 0.5D));

    killingBlow();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
    assertThat(zombie.location().x()).isEqualTo(MOB_X);
  }

  @Test
  void theDeathSaveStillCarriesAHeldMob() {
    learn(1);
    FakeLiving zombie = grabbed(MutationKit.zombie(bench.world, MOB_X, SignatureBench.Y, 0.5D));
    bench.player.setSneaking(false);

    killingBlow();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
    assertThat(zombie.location().distance(bench.player.location())).isLessThan(2D);
  }

  @Test
  void aPunchOlderThanTheMemoryIsNotCarried() {
    learn(1);
    bench.handler("chronos", "unarmed", AbilitySlot.SECOND, RecallGrip.class).getConfig().punchMemoryMillis = -1L;
    FakeLiving zombie = punched(MutationKit.zombie(bench.world, MOB_X, SignatureBench.Y, 0.5D));

    recall.recall();

    assertThat(zombie.location().x()).isEqualTo(MOB_X);
  }

  @Test
  void aHitWithAWeaponIsNotRemembered() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, MOB_X, SignatureBench.Y, 0.5D);
    atTheFight();
    bench.player.holding(new FakeItem(Id.minecraft("iron_sword"), 1));
    bench.kit.hit(bench.player, zombie, 1D, false);

    recall.recall();

    assertThat(zombie.location().x()).isEqualTo(MOB_X);
  }

  @Test
  void aPunchedVillagerOrCowStaysBehind() {
    learn(1);
    FakeLiving villager = punched(bench.world.add(new FakeLiving(Id.minecraft("villager"), new Loc(bench.world, MOB_X, SignatureBench.Y, 0.5D))));
    recall.recall();
    assertThat(villager.location().x()).isEqualTo(MOB_X);
  }

  @Test
  void aPunchedPlayerStaysBehind() {
    learn(1);
    atTheFight();
    FakePlayer other = bench.platform.player("Brawler", MOB_X, SignatureBench.Y, 0.5D);
    bench.player.holding(FakeItem.empty());
    bench.adapt.post(new EntityDamageByEntityEvent(other, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));

    recall.recall();

    assertThat(other.location().x()).isEqualTo(MOB_X);
  }

  @Test
  void aPunchedBossStaysBehind() {
    learn(1);
    FakeLiving boss = MutationKit.zombie(bench.world, MOB_X, SignatureBench.Y, 0.5D);
    boss.trait(EntityTrait.BOSS);
    punched(boss);

    recall.recall();

    assertThat(boss.location().x()).isEqualTo(MOB_X);
  }

  @Test
  void yourOwnPetStaysBehind() {
    learn(1);
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, MOB_X, SignatureBench.Y, 0.5D));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.trait(EntityTrait.ENEMY);
    wolf.setTameOwner(bench.player.uuid());
    punched(bench.world.add(wolf));

    recall.recall();

    assertThat(wolf.location().x()).isEqualTo(MOB_X);
  }

  @Test
  void aHeldMobWinsOverTheLastPunchedOne() {
    learn(1);
    FakeLiving punchedZombie = MutationKit.zombie(bench.world, MOB_X, SignatureBench.Y, 2.5D);
    FakeLiving heldZombie = MutationKit.zombie(bench.world, MOB_X, SignatureBench.Y, 0.5D);
    punched(punchedZombie);
    grab(heldZombie);

    recall.recall();

    assertThat(heldZombie.location().distance(bench.player.location())).isLessThan(2D);
    assertThat(punchedZombie.location().x()).isEqualTo(MOB_X);
  }

  private void learn(int level) {
    bench.ability("chronos", "unarmed", AbilitySlot.SECOND, level);
  }

  private void atTheFight() {
    recall.mark();
    recall.walkTo(FIGHT_X, 0.5D);
  }

  private FakeLiving grabbed(FakeLiving mob) {
    atTheFight();
    grab(mob);
    return mob;
  }

  private void grab(FakeLiving mob) {
    bench.upgrade("unarmed", SeismicThrow.class, 1);
    bench.player.holding(new FakeItem(RecallKitBench.CLOCK, 4));
    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, mob, 1D, false);
  }

  private FakeLiving punched(FakeLiving mob) {
    atTheFight();
    bench.player.holding(FakeItem.empty());
    bench.kit.hit(bench.player, mob, 1D, false);
    return mob;
  }

  private void killingBlow() {
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 500D, FinalDamage.IDENTITY));
    bench.advance(5);
  }

  private static final class Giant extends FakeLiving {
    private Giant(Loc at) {
      super(Id.minecraft("ravager"), at);
      trait(EntityTrait.ENEMY);
      trait(EntityTrait.MONSTER);
    }

    @Override
    public double height() {
      return 2.9D;
    }
  }
}
