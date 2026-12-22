package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Axes, third ability: Hatchet Door follows a thrown axe through a blink into a cleave. */
class HatchetDoorTest {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final double TARGET_Z = 8.5D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;
  private Worldsplitter splitter;
  private HatchetDoor door;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillAxes.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSwapAfterTheHitBlinksBesideTheStruckMobAndTheNextSwingCleavesForThirtyPercentMore() {
    learn(1);
    FakeLiving target = zombie(0.5D, TARGET_Z);
    FakeLiving bystander = zombie(1.7D, TARGET_Z + 0.5D);
    double health = bench.player.health();

    hit(throwAxe(), target);
    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isTrue();
    assertThat(bench.player.location().distance(target.location())).isLessThan(1.5D);
    assertThat(bench.player.health()).as("Phase Step's price").isLessThan(health);
    assertThat(swing(target)).isCloseTo(6D * 1.3D, within(1.0E-9D));
    bench.advance(2);
    assertThat(bystander.damageTaken()).as("the full cleave arc").isGreaterThan(0D);
  }

  @Test
  void theCleaveBonusGrowsWithTheLevel() {
    learn(3);
    FakeLiving target = zombie(0.5D, TARGET_Z);

    hit(throwAxe(), target);
    swap();

    assertThat(swing(target)).isCloseTo(6D * 1.6D, within(1.0E-9D));
  }

  @Test
  void aSwingAfterTheCleaveWindowGetsNoBonus() {
    learn(3);
    FakeLiving target = zombie(0.5D, TARGET_Z);
    hit(throwAxe(), target);
    swap();
    clock.advance(1_100L);

    assertThat(swing(target)).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aBlockHitOpensTheDoorAtTheBlock() {
    learn(1);
    ProjectileRef axe = throwAxe();
    Loc stuck = new Loc(bench.world, 0.5D, SignatureBench.Y + 0.4D, TARGET_Z);
    ((FakeEntity) axe).moveTo(stuck);
    bench.adapt.post(new ProjectileHitEvent(axe, null, bench.world.blockAt(0, SignatureBench.Y, 9), null));
    bench.advance(2);

    assertThat(swap().isCancelled()).isTrue();
    assertThat(bench.player.location().z()).isCloseTo(TARGET_Z, within(1.0E-9D));
  }

  @Test
  void theWindowClosesTwoSecondsAfterTheHit() {
    learn(3);
    FakeLiving target = zombie(0.5D, TARGET_Z);
    hit(throwAxe(), target);
    clock.advance(2_100L);

    assertThat(swap().isCancelled()).isFalse();
    assertThat(bench.player.location().z()).isEqualTo(0.5D);
  }

  @Test
  void aRefusedArrivalSpendsNothingAndKeepsTheSwap() {
    learn(1);
    FakeLiving target = zombie(0.5D, TARGET_Z);
    hit(throwAxe(), target);
    double health = bench.player.health();

    PlayerSwapHandItemsEvent swap = NoEntry.past(-1D, this::swap);

    assertThat(swap.isCancelled()).isFalse();
    assertThat(bench.player.location().z()).isEqualTo(0.5D);
    assertThat(bench.player.health()).isEqualTo(health);
    assertThat(bench.ready(door)).isTrue();
  }

  @Test
  void theDoorWaitsOutItsCooldownWhichShrinksWithTheLevel() {
    learn(1);
    FakeLiving target = zombie(0.5D, TARGET_Z);
    hit(throwAxe(), target);
    swap();
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));
    splitter.clearCooldown(bench.player);

    hit(throwAxe(), target);

    assertThat(swap().isCancelled()).isFalse();
    assertThat(bench.player.location().z()).isEqualTo(0.5D);
    assertThat(door.cooldownMillis(1)).isEqualTo(8_000L);
    assertThat(door.cooldownMillis(2)).isEqualTo(6_000L);
    assertThat(door.cooldownMillis(3)).isEqualTo(5_000L);
  }

  @Test
  void aSwapWithNoThrownAxeHitDoesNothing() {
    learn(3);
    zombie(0.5D, TARGET_Z);

    assertThat(swap().isCancelled()).isFalse();
    assertThat(bench.player.location().z()).isEqualTo(0.5D);
  }

  private void learn(int level) {
    bench.ability("rift", "axes", AbilitySlot.THIRD, level);
    door = bench.handler("rift", "axes", AbilitySlot.THIRD, HatchetDoor.class);
    assertThat(door).isNotNull();
    splitter = bench.upgrade("axes", Worldsplitter.class, 1);
    bench.upgrade("axes", SunderingCleave.class, 1);
    bench.upgrade("rift", PhaseStep.class, 1);
  }

  private FakeLiving zombie(double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  private ProjectileRef throwAxe() {
    List<EntityRef> before = new ArrayList<>(bench.world.entities());
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    ProjectileRef found = null;
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef projectile && projectile.isValid() && SNOWBALL.equals(projectile.type())
          && !before.contains(entity)) {
        found = projectile;
      }
    }
    assertThat(found).as("a thrown axe").isNotNull();
    return found;
  }

  private void hit(ProjectileRef axe, FakeLiving target) {
    bench.adapt.post(new ProjectileHitEvent(axe, target, null, null));
    bench.advance(2);
  }

  private PlayerSwapHandItemsEvent swap() {
    PlayerSwapHandItemsEvent e = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));
    bench.advance(2);
    return e;
  }

  private double swing(FakeLiving target) {
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    return bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 6D, false, FinalDamage.IDENTITY)).damage();
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
