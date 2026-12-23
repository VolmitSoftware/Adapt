package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Ranged, first ability: Smash Volley. */
class SmashVolleyTest {
  private static final int ARROW_SLOT = 9;
  private static final int BOW_SLOT = 1;

  @TempDir
  Path data;

  private final Claim claim = new Claim();
  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "ranged", SkillRanged.class);
    AdaptApi.protection().register(claim);
  }

  @AfterEach
  void stop() {
    AdaptApi.protection().unregister(claim);
    k.close();
  }

  @Test
  void levelOneLoosesThreeArrowsFromTheInventoryAtTheNearestCreatures() {
    k.learn(AbilitySlot.FIRST, 1, SmashVolley.class);
    FakeLiving smashed = setUp(10, 6);

    k.smash(smashed, 4F);

    List<FakeProjectile> shots = k.bench.player.launched();
    assertThat(shots).hasSize(3);
    assertThat(arrowsLeft()).isEqualTo(7);
    assertThat(shots).allMatch((FakeProjectile shot) -> shot.shooter() == k.bench.player);
  }

  @Test
  void levelThreeLoosesEightArrows() {
    k.learn(AbilitySlot.FIRST, 3, SmashVolley.class);
    FakeLiving smashed = setUp(20, 10);

    k.smash(smashed, 4F);

    assertThat(k.bench.player.launched()).hasSize(8);
    assertThat(arrowsLeft()).isEqualTo(12);
  }

  @Test
  void theVolleyStopsWhenTheArrowsRunOut() {
    k.learn(AbilitySlot.FIRST, 3, SmashVolley.class);
    FakeLiving smashed = setUp(2, 10);

    k.smash(smashed, 4F);

    assertThat(k.bench.player.launched()).hasSize(2);
    assertThat(arrowsLeft()).isZero();
  }

  @Test
  void theBestHotbarBowsPowerFlameAndPunchRideOnEveryArrow() {
    k.learn(AbilitySlot.FIRST, 1, SmashVolley.class);
    FakeLiving smashed = setUp(10, 4);
    k.bench.player.inventory().setItem(BOW_SLOT, FakeItem.tool("bow", 384).enchant("power", 3).enchant("flame", 1)
        .enchant("punch", 2));

    k.smash(smashed, 4F);

    FakeProjectile shot = k.bench.player.launched().get(0);
    assertThat(shot.damage()).isCloseTo(2D + (3 * 0.5D) + 0.5D, within(1.0E-6D));
    assertThat(shot.fireTicks()).isEqualTo(100);
    FakeLiving struck = k.zombie(3.5D, 0.5D);
    k.bench.adapt.post(new EntityDamageByEntityEvent(struck, shot, k.bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
    assertThat(struck.velocity().withY(0D).length()).isGreaterThan(1D);
  }

  @Test
  void everyArrowStillFliesAtItsTargetOnceItHasLeftTheSmash() {
    k.learn(AbilitySlot.FIRST, 1, SmashVolley.class);
    FakeLiving smashed = setUp(10, 6);

    k.smash(smashed, 4F);
    k.bench.advance(3);

    assertThat(k.bench.player.launched()).hasSize(3)
        .allMatch((FakeProjectile shot) -> shot.velocity().length() > 1D);
  }

  @Test
  void theArrowsPassTheSmashedCreatureAndStopAtAnyOther() {
    k.learn(AbilitySlot.FIRST, 1, SmashVolley.class);
    FakeLiving smashed = setUp(10, 4);
    k.smash(smashed, 4F);
    FakeProjectile shot = k.bench.player.launched().get(0);

    assertThat(k.bench.adapt.post(new ProjectileHitEvent(shot, smashed, null, null)).isCancelled()).isTrue();
    assertThat(k.bench.adapt.post(new ProjectileHitEvent(shot, k.zombie(3.5D, 0.5D), null, null)).isCancelled()).isFalse();
  }

  @Test
  void infinityNeverSparesAnArrow() {
    k.learn(AbilitySlot.FIRST, 1, SmashVolley.class);
    FakeLiving smashed = setUp(10, 4);
    k.bench.player.inventory().setItem(BOW_SLOT, FakeItem.tool("bow", 384).enchant("infinity", 1));

    k.smash(smashed, 4F);

    assertThat(k.bench.player.launched()).hasSize(3);
    assertThat(arrowsLeft()).isEqualTo(7);
  }

  @Test
  void volleyArrowsAreTheShootersOwnLaunchesSoArrowAdaptationsApply() {
    k.learn(AbilitySlot.FIRST, 1, SmashVolley.class);
    FakeLiving smashed = setUp(10, 4);

    k.smash(smashed, 4F);

    assertThat(k.bench.player.launched()).isNotEmpty()
        .noneMatch(RangedProjectiles::isCopy)
        .allMatch((FakeProjectile shot) -> shot.shooterId().equals(k.bench.player.uuid()));
  }

  @Test
  void protectedCreaturesDrawNoArrowsAndSpendNone() {
    k.learn(AbilitySlot.FIRST, 3, SmashVolley.class);
    FakeLiving smashed = setUp(10, 4);
    claim.closed = true;

    k.smash(smashed, 4F);

    assertThat(k.bench.player.launched()).isEmpty();
    assertThat(arrowsLeft()).isEqualTo(10);
  }

  @Test
  void creaturesPastTheRangeDrawNoArrows() {
    k.learn(AbilitySlot.FIRST, 3, SmashVolley.class);
    k.holdMace();
    k.bench.player.inventory().setItem(ARROW_SLOT, arrows(10));
    FakeLiving smashed = k.zombie(1.5D, 0.5D);
    k.zombie(0.5D, 20.5D);

    k.smash(smashed, 4F);

    assertThat(k.bench.player.launched()).isEmpty();
  }

  /** A mace in hand, {@code arrows} arrows in the pack, the smashed zombie and {@code others} more within range. */
  private FakeLiving setUp(int arrows, int others) {
    k.holdMace();
    k.bench.player.inventory().setItem(ARROW_SLOT, arrows(arrows));
    FakeLiving smashed = k.zombie(1.5D, 0.5D);
    for (int i = 0; i < others; i++) {
      k.zombie(-4.5D + i, 6.5D);
    }
    return smashed;
  }

  private static ItemRef arrows(int count) {
    FakeItem stack = FakeItem.of("arrow");
    stack.setAmount(count);
    return stack;
  }

  private int arrowsLeft() {
    ItemRef stack = k.bench.player.inventory().item(ARROW_SLOT);
    return stack == null || stack.isEmpty() ? 0 : stack.amount();
  }

  /** A protector that refuses creature damage while closed, as a claim does. */
  private static final class Claim implements Protector {
    private volatile boolean closed;

    @Override
    public String name() {
      return "claim";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return !closed || (check != ProtectionCheck.PVE && check != ProtectionCheck.PVP);
    }
  }
}
