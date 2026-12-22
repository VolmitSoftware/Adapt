package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.IronGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Blocking, third ability: Loaded Palms turns an Iron Guard parry into combo stacks and a loaded finisher. */
class LoadedPalmsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;
  private IronGuard guard;
  private UnbrokenCombo combo;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillBlocking.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private LoadedPalms learn(int level) {
    bench.ability("unarmed", "blocking", AbilitySlot.FIRST, 3);
    bench.kit.learn("unarmed", "blocking", AbilitySlot.THIRD, level);
    guard = bench.handler("unarmed", "blocking", AbilitySlot.FIRST, IronGuard.class);
    combo = bench.upgrade("unarmed", UnbrokenCombo.class, 3);
    return bench.handler("unarmed", "blocking", AbilitySlot.THIRD, LoadedPalms.class);
  }

  /** Iron Guard stops {@code damage} from {@code attacker}; its own cooldown is cleared first. */
  private EntityDamageByEntityEvent parry(FakeLiving attacker, double damage) {
    clear(guard, "cooldownMillisAtFirstLevel");
    clear(guard, "cooldownMillisAtTopLevel");
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, FakeItem.empty(),
        bench.world.blockAt(0, SignatureBench.Y - 1, 1), BlockFace.UP, new Vec3(0.5D, SignatureBench.Y, 1.5D),
        UseResult.DEFAULT, UseResult.DEFAULT));
    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
    bench.advance(1);
    return hit;
  }

  private static void clear(IronGuard guard, String field) {
    try {
      Field cooldown = IronGuard.Config.class.getDeclaredField(field);
      cooldown.setAccessible(true);
      cooldown.setDouble(guard.getConfig(), 0D);
    } catch (ReflectiveOperationException failure) {
      throw new AssertionError(failure);
    }
  }

  /** Builds the combo to one stack short of three below its maximum, so a parry fills it. */
  private void nearlyFull(FakeLiving target) {
    moves.combo(target, 3, combo.getMaxStacks(3) - 3);
  }

  /** Damage dealt to {@code target} by a sneaking bare-hand hit: the finisher's loaded share. */
  private double finisher(FakeLiving target) {
    double before = target.damageTaken();
    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, target, 1D, false);
    bench.player.setSneaking(false);
    return target.damageTaken() - before;
  }

  @Test
  void aParryAddsThreeComboStacks() {
    learn(1);

    assertThat(parry(zombie, 8D).isCancelled()).isTrue();

    assertThat(UnarmedKit.stacks(bench.player)).isEqualTo(3);
  }

  @Test
  void aFinisherAfterAMobParryReturnsTheCaughtDamageAtTheFirstLevel() {
    learn(1);
    nearlyFull(zombie);
    parry(zombie, 8D);

    assertThat(finisher(zombie)).isCloseTo(8D, within(1.0E-6D));
  }

  @Test
  void theTopLevelReturnsTwiceTheCaughtDamage() {
    learn(3);
    nearlyFull(zombie);
    parry(zombie, 8D);

    assertThat(finisher(zombie)).isCloseTo(16D, within(1.0E-6D));
  }

  @Test
  void theCaughtDamageIsCappedAtTwentyBeforeTheMultiplier() {
    learn(3);
    nearlyFull(zombie);
    parry(zombie, 90D);

    assertThat(finisher(zombie)).isCloseTo(40D, within(1.0E-6D));
  }

  @Test
  void theLoadedFinisherKnocksAMobDown() {
    learn(1);
    nearlyFull(zombie);
    parry(zombie, 8D);

    finisher(zombie);

    assertThat(Roots.dazed(zombie) || zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aPlainFinisherWithoutAParryReturnsNothing() {
    learn(1);
    moves.combo(zombie, 3, combo.getMaxStacks(3));

    assertThat(finisher(zombie)).isZero();
  }

  @Test
  void aFinisherAfterTheWindowReturnsNothing() throws InterruptedException {
    LoadedPalms palms = learn(1);
    palms.getConfig().windowMillis = 30L;
    nearlyFull(zombie);
    parry(zombie, 8D);
    Thread.sleep(60L);

    assertThat(finisher(zombie)).isZero();
  }

  @Test
  void aCaughtHitIsSpentByTheFirstFinisherOnly() {
    learn(1);
    nearlyFull(zombie);
    parry(zombie, 8D);
    assertThat(finisher(zombie)).isGreaterThan(0D);

    moves.combo(zombie, 3, combo.getMaxStacks(3));

    assertThat(finisher(zombie)).isZero();
  }

  @Test
  void aMobParryReadiesTheFinisherAtMostOncePerSpacing() {
    learn(1);
    moves.finish(zombie, 3);
    assertThat(UnbrokenCombo.finish(bench.player, zombie, true)).isFalse();

    parry(zombie, 8D);
    assertThat(UnbrokenCombo.finish(bench.player, zombie, true)).isTrue();

    parry(zombie, 8D);
    assertThat(UnbrokenCombo.finish(bench.player, zombie, true)).isFalse();
  }

  @Test
  void aPlayersHitNeverReadiesTheFinisher() {
    learn(1);
    FakePlayer foe = bench.platform.player("Foe", 0.5D, SignatureBench.Y, 2.5D);
    moves.finish(zombie, 3);

    parry(foe, 8D);

    assertThat(UnarmedKit.stacks(bench.player)).isEqualTo(3);
    assertThat(UnbrokenCombo.finish(bench.player, zombie, true)).isFalse();
  }

  @Test
  void aReturnAgainstAPlayerIsHalvedAndOnlySlows() {
    learn(1);
    FakePlayer foe = bench.platform.player("Foe", 0.5D, SignatureBench.Y, 2.5D);
    nearlyFull(zombie);
    parry(foe, 8D);

    assertThat(finisher(foe)).isCloseTo(4D, within(1.0E-6D));
    assertThat(foe.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aFarmedAttackerOnlyAddsStacks() {
    learn(1);
    bench.adapt.post(new CreatureSpawnEvent(zombie, zombie.location(), CreatureSpawnEvent.Reason.SPAWNER));
    moves.finish(zombie, 3);
    nearlyFull(zombie);

    parry(zombie, 8D);

    assertThat(UnarmedKit.stacks(bench.player)).isEqualTo(combo.getMaxStacks(3));
    assertThat(UnbrokenCombo.finish(bench.player, zombie, true)).isFalse();
    assertThat(finisher(zombie)).isZero();
  }

  @Test
  void aParryCuesTheLoadedForearmAndTheFinisherTheRing() {
    learn(1);
    nearlyFull(zombie);
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      parry(zombie, 8D);
      assertThat(spy.named("loaded_palms")).singleElement()
          .satisfies((UnarmedCueSpy.Sent sent) -> assertThat(sent.args().flag("finish")).isFalse());

      finisher(zombie);

      assertThat(spy.named("loaded_palms")).hasSize(2);
      assertThat(spy.named("loaded_palms").get(1).args().flag("finish")).isTrue();
    }
  }
}
