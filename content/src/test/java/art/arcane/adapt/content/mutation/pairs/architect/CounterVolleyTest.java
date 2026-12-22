package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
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

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Architect leading Blocking, third ability: Counter Volley loads a brick per blocked hit and throws them all back. */
class CounterVolleyTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");
  private static final Id OBSIDIAN = Id.minecraft("obsidian");

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "blocking", SkillBlocking.class);
    rig.bench.platform.items().hardness("stone", 1.5F, 6F).hardness("bricks", 2F, 6F).hardness("sand", 0.5F, 0.5F)
        .hardness("obsidian", 50F, 1200F);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private CounterVolley learn(int level) {
    CounterVolley volley = rig.learn(AbilitySlot.THIRD, level, CounterVolley.class);
    equip();
    return volley;
  }

  /** Mirror Guard, Brickbat, a raised shield in the off hand and stone in hotbar slot 3. */
  private void equip() {
    rig.bench.upgrade("blocking", MirrorGuard.class, 4);
    rig.adaptation("architect", ArchitectBrickbat.class, 1);
    FakePlayer player = rig.bench.player;
    player.inventory().setOffHand(FakeItem.tool("shield", 336));
    player.setBlocking(true);
    stack(3, "stone", 64);
  }

  private void stack(int slot, String type, int amount) {
    FakeItem item = FakeItem.of(type);
    item.setAmount(amount);
    rig.bench.player.inventory().setItem(slot, item);
  }

  private int amount(int slot) {
    ItemRef item = rig.bench.player.inventory().item(slot);
    return item == null || item.isEmpty() ? 0 : item.amount();
  }

  /** A hit the raised shield fully blocked, as the vanilla block reports it. */
  private void blocked(EntityRef damager, EntityRef causer) {
    MirrorGuard.notifyBlocked(rig.bench.player, new EntityDamageByEntityEvent(rig.bench.player, damager, causer,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 5D, false, FinalDamage.IDENTITY));
  }

  private void blocked(FakeLiving attacker, int times) {
    for (int hit = 0; hit < times; hit++) {
      blocked(attacker, attacker);
    }
  }

  /** Lets every brick of the volley leave the hand. */
  private List<ProjectileRef> thrown() {
    rig.bench.advance(12);
    return rig.balls();
  }

  /** Lands every thrown brick on {@code target}. */
  private void land(List<ProjectileRef> bricks, FakeLiving target) {
    for (ProjectileRef brick : bricks) {
      rig.bench.adapt.post(new ProjectileHitEvent(brick, target, null, null));
    }
    rig.bench.advance(20);
  }

  private double perBrick(Id type, double multiplier) {
    return Math.min(12D, ArchitectBrickbat.heft(type) * multiplier);
  }

  @Test
  void aBlockedHitLoadsOneBrickWithoutThrowing() {
    CounterVolley volley = learn(1);
    FakeLiving zombie = rig.zombie(0.5D, Y, 3.5D);

    blocked(zombie, 1);

    assertThat(volley.loaded(rig.bench.player, System.currentTimeMillis())).isEqualTo(1);
    assertThat(thrown()).isEmpty();
    assertThat(amount(3)).isEqualTo(64);
  }

  @Test
  void aBlockAtFullLoadThrowsEveryBrickAtTheAttacker() {
    CounterVolley volley = learn(1);
    FakeLiving zombie = rig.zombie(0.5D, Y, 3.5D);

    blocked(zombie, 3);
    assertThat(thrown()).isEmpty();
    blocked(zombie, 1);
    List<ProjectileRef> bricks = thrown();

    assertThat(bricks).hasSize(3);
    assertThat(amount(3)).isEqualTo(61);
    assertThat(volley.loaded(rig.bench.player, System.currentTimeMillis())).isZero();
    land(bricks, zombie);
    assertThat(zombie.damageTaken()).isCloseTo(3 * perBrick(STONE, 1.2D), within(0.01D));
    assertThat(rig.bench.profile.getData().getStat("architect.counter-volley.bricks-thrown")).isEqualTo(3D);
  }

  @Test
  void higherLevelsLoadMoreAndHitHarder() {
    learn(3);
    FakeLiving zombie = rig.zombie(0.5D, Y, 3.5D);

    blocked(zombie, 5);
    assertThat(thrown()).isEmpty();
    blocked(zombie, 1);
    List<ProjectileRef> bricks = thrown();

    assertThat(bricks).hasSize(5);
    land(bricks, zombie);
    assertThat(zombie.damageTaken()).isCloseTo(5 * perBrick(STONE, 1.6D), within(0.01D));
  }

  @Test
  void aMirrorGuardCancelThrowsTheLoadAtOnce() {
    learn(1);
    FakeLiving zombie = rig.zombie(0.5D, Y, 2.5D);
    blocked(zombie, 1);

    FakePlayer player = rig.bench.player;
    rig.bench.adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, null, player.inventory().offHand(), null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
    EntityDamageByEntityEvent hit = rig.bench.adapt.post(new EntityDamageByEntityEvent(player, zombie, zombie,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isTrue();
    assertThat(thrown()).hasSize(2);
  }

  @Test
  void aBlockedShotSendsTheVolleyAtTheShooter() {
    learn(1);
    FakeLiving skeleton = rig.zombie(0.5D, Y, 12.5D);
    FakeProjectile arrow = rig.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(rig.bench.world, 0.5D, Y + 1.5D, 1.5D)));
    arrow.setShooter(skeleton);

    for (int hit = 0; hit < 4; hit++) {
      blocked(arrow, skeleton);
    }
    List<ProjectileRef> bricks = thrown();

    assertThat(bricks).hasSize(3);
    land(bricks, skeleton);
    assertThat(skeleton.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void anAttackerOutOfReachGetsNoVolley() {
    learn(1);
    FakeLiving zombie = rig.zombie(0.5D, Y, 30.5D);

    blocked(zombie, 4);

    assertThat(thrown()).isEmpty();
    assertThat(amount(3)).isEqualTo(64);
  }

  @Test
  void theLoadIsLostSoonAfterTheLastBlock() throws InterruptedException {
    CounterVolley volley = learn(1);
    volley.getConfig().loadDecayMillis = 100L;
    FakeLiving zombie = rig.zombie(0.5D, Y, 3.5D);

    blocked(zombie, 2);
    Thread.sleep(150L);
    rig.bench.advance(3);
    blocked(zombie, 1);

    assertThat(volley.loaded(rig.bench.player, System.currentTimeMillis())).isEqualTo(1);
  }

  @Test
  void theHeldStackAndARecentlyBuiltStackAreNeverThrown() {
    learn(1);
    FakePlayer player = rig.bench.player;
    stack(0, "bricks", 64);
    stack(5, "sand", 64);
    player.inventory().setHeldSlot(3);
    rig.place(4, Y, 4, "stone");
    player.inventory().setHeldSlot(0);
    FakeLiving zombie = rig.zombie(0.5D, Y, 3.5D);

    blocked(zombie, 4);

    assertThat(thrown()).hasSize(3);
    assertThat(amount(0)).isEqualTo(64);
    assertThat(amount(3)).isEqualTo(64);
    assertThat(amount(5)).isEqualTo(61);
  }

  @Test
  void heaviestBricksGoFirstUnlessThePlayerPicksLightest() {
    MutationAdaptation adaptation = rig.bench.ability("architect", "blocking", AbilitySlot.THIRD, 1);
    equip();
    stack(4, "obsidian", 2);
    stack(5, "sand", 64);
    FakeLiving zombie = rig.zombie(0.5D, Y, 3.5D);

    blocked(zombie, 4);
    List<ProjectileRef> bricks = thrown();

    assertThat(bricks).hasSize(3);
    assertThat(amount(4)).isZero();
    assertThat(amount(3)).isEqualTo(63);
    assertThat(amount(5)).isEqualTo(64);
    land(bricks.subList(0, 2), zombie);
    assertThat(zombie.damageTaken()).isCloseTo(2 * perBrick(OBSIDIAN, 1.2D), within(0.01D));

    assertThat(PlayerPreferences.set(adaptation, rig.bench.profile, CounterVolley.LIGHTEST_FIRST, CommonPreferences.Toggle.ON)).isTrue();
    blocked(rig.zombie(1.5D, Y, 3.5D), 4);
    thrown();

    assertThat(amount(5)).isEqualTo(61);
    assertThat(amount(3)).isEqualTo(63);
  }

  @Test
  void aVolleyAtAPlayerDealsAtMostEightInAll() throws ReflectiveOperationException {
    learn(3);
    stack(4, "obsidian", 64);
    hitPlayers(true);
    FakePlayer archer = rig.bench.platform.player("Archer", 0.5D, Y, 3.5D);

    blocked(archer, 6);
    List<ProjectileRef> bricks = thrown();

    assertThat(bricks).hasSize(1);
    double before = archer.health();
    land(bricks, archer);
    assertThat(before - archer.health()).isCloseTo(8D, within(0.01D));
  }

  private void hitPlayers(boolean allowed) throws ReflectiveOperationException {
    ArchitectBrickbat brickbat = rig.adaptationOf("architect", ArchitectBrickbat.class);
    Object config = brickbat.getConfig();
    Field field = config.getClass().getDeclaredField("hitPlayers");
    field.setAccessible(true);
    field.setBoolean(config, allowed);
  }
}
