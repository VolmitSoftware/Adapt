package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.mutation.pairs.ClosedLanding;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Rift, first ability: Rift Lunge blinks a sprinting swing onto a far creature. */
class RiftLungeTest {
  @TempDir
  Path data;

  private LungeBench swords;
  private SwordsLungeStrike lunge;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillRift.class));
    swords.floor(12);
    swords.bench.player.setSprinting(true);
    lunge = swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aDeniedArrivalDoesNotGiveTheSwingRemoteReach() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 3);
    FakeLiving target = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 7.5D);
    ClosedLanding.past(3D, () -> {
      swing();
      return null;
    });
    assertThat(swords.bench.player.location().z()).isEqualTo(0.5D);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void aSwingAtAFarCreatureBlinksYouToItAndLands() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    assertThat(swords.bench.handler("swords", "rift", AbilitySlot.FIRST, RiftLunge.class)).isNotNull();
    FakeLiving zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 7.5D);

    swing();

    assertThat(swords.bench.player.location().z()).isCloseTo(6.3D, within(1.0E-9D));
    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void theFirstLevelDoesNotReachTwelveBlocks() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 10.5D);

    swing();

    assertThat(swords.bench.player.location().z()).isEqualTo(0.5D);
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void theTopLevelReachesTenBlocks() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 3);
    MutationKit.zombie(swords.bench.world, 0.5D, 61D, 10.5D);

    swing();

    assertThat(swords.bench.player.location().z()).isCloseTo(9.3D, within(1.0E-9D));
  }

  @Test
  void aCreatureWithinReachIsLeftToTheSwing() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 2.5D);

    swing();

    assertThat(swords.bench.player.location().z()).isEqualTo(0.5D);
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aBlinkLeavesYouWhereYouArrive() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    AbilityHitLiving zombie = mob(7.5D);

    swing();
    swords.bench.advance(5);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(swords.bench.player.location().z()).isCloseTo(6.3D, within(1.0E-9D));
    assertThat(swords.bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(lunges()).isZero();
  }

  @Test
  void theSameClickDoesNotAirDash() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    assertThat(AgilityDash.yielded(swords.bench.player)).isFalse();
    mob(7.5D);

    swing();

    assertThat(AgilityDash.yielded(swords.bench.player)).isTrue();
    later(1);
    assertThat(AgilityDash.yielded(swords.bench.player)).isFalse();
  }

  @Test
  void aBlinkThatLandsTicksLaterLeavesYouWhereYouArrive() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    AbilityHitLiving zombie = mob(7.5D);
    swords.bench.player.slowTeleports();

    swing();
    later(3);
    double before = zombie.damageTaken();
    swords.bench.player.arrive();
    later(5);

    assertThat(before).isZero();
    assertThat(zombie.damageTaken()).isPositive();
    assertThat(swords.bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(lunges()).isZero();
  }

  @Test
  void theNextHitAfterABlinkStillLunges() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    AbilityHitLiving zombie = mob(7.5D);
    swing();
    later(2);
    swords.bench.player.setVelocity(Vec3.ZERO);

    swords.bench.kit.hit(swords.bench.player, zombie, 2D, false);
    later(2);

    assertThat(lunges()).isEqualTo(1D);
    assertThat(swords.bench.player.velocity().z()).isPositive();
  }

  @Test
  void aSwingWhileTheBlinkCoolsDownLungesAsBefore() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    mob(7.5D);
    swing();
    later(2);
    swords.bench.player.moveTo(new Loc(swords.bench.world, 0.5D, 61D, 0.5D));
    swords.bench.player.setVelocity(Vec3.ZERO);

    swing();
    AbilityHitLiving near = mob(2.5D);
    swords.bench.kit.hit(swords.bench.player, near, 2D, false);
    later(2);

    assertThat(swords.bench.player.location().z()).isEqualTo(0.5D);
    assertLunged();
  }

  @Test
  void aBlockedLandingLeavesTheLungeAlone() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    mob(7.5D);
    ClosedLanding.past(3D, () -> {
      swing();
      return null;
    });

    swords.bench.kit.hit(swords.bench.player, mob(2.5D), 2D, false);
    later(2);

    assertLunged();
  }

  @Test
  void aCreatureWithinReachIsLungedAtAsBefore() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 3);
    AbilityHitLiving zombie = mob(2.5D);

    swing();
    swords.bench.kit.hit(swords.bench.player, zombie, 2D, false);
    later(2);

    assertLunged();
    swords.bench.player.setVelocity(Vec3.ZERO);
    swords.bench.kit.hit(swords.bench.player, zombie, 2D, false);
    later(2);
    assertThat(lunges()).isEqualTo(1D);
    assertThat(swords.bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theMasterworkLungeGivesWayToABlinkEvenWhenHeldBack() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    swords.bench.profile.getData().addMasterwork(Id.adapt("swords"));
    mob(5.5D);
    Subscription shaper = SwordsLungeStrike.onQueue(Id.adapt("test/shaper"), new SwordsLungeStrike.LungeShaper() {
      @Override
      public double extraReach(PlayerRef player) {
        return 0D;
      }

      @Override
      public int delayTicks(PlayerRef player) {
        return 3;
      }
    });
    try {
      swing();
      later(6);
    } finally {
      shaper.cancel();
    }

    assertThat(swords.bench.player.location().z()).isCloseTo(4.3D, within(1.0E-9D));
    assertThat(swords.bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void duelistsVerdictsLungeGivesWayToABlink() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    awakenedForLunges();
    mob(6.5D);

    swing();
    later(5);

    assertThat(swords.bench.player.location().z()).isCloseTo(5.3D, within(1.0E-9D));
    assertThat(swords.bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(stat("swords.duelists-verdict.lunges")).isZero();
  }

  @Test
  void duelistsVerdictLungesWhileTheBlinkCoolsDown() {
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
    awakenedForLunges();
    mob(6.5D);
    swing();
    later(2);
    swords.bench.player.moveTo(new Loc(swords.bench.world, 0.5D, 61D, 0.5D));
    swords.bench.player.setVelocity(Vec3.ZERO);

    swing();
    later(2);

    assertThat(swords.bench.player.velocity().z()).isPositive();
    assertThat(stat("swords.duelists-verdict.lunges")).isEqualTo(1D);
  }

  private void assertLunged() {
    assertThat(lunges()).isEqualTo(1D);
    assertThat(swords.bench.player.velocity().z()).isPositive();
  }

  private double lunges() {
    return stat("swords.lunge-strike.lunges");
  }

  private double stat(String key) {
    return swords.bench.profile.getData().getStat(key);
  }

  /** Puts a sword awakened to its Lunge tier in the player's hand. */
  private void awakenedForLunges() {
    swords.bench.upgrade("swords", DuelistsVerdict.class, 1);
    FakeItem sword = FakeItem.tool("iron_sword", 250);
    ItemRef awakened = swords.bench.adapt.post(new PrepareAnvilEvent(swords.bench.player, InventoryKind.ANVIL,
        List.of(sword.copy()), sword, "Oathkeeper", 1)).result();
    awakened.data().set(DataKey.adapt("awakened_blade_kills", DataCodecs.INT), 300);
    swords.bench.player.holding(awakened);
  }

  /** A mob whose damage reaches Adapt as the player's own hit, as on a server. */
  private AbilityHitLiving mob(double z) {
    AbilityHitLiving mob = new AbilityHitLiving(swords.bench.adapt, lunge, Id.minecraft("zombie"),
        new Loc(swords.bench.world, 0.5D, 61D, z));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return swords.bench.world.add(mob);
  }

  private void later(int ticks) {
    swords.bench.player.setTicksLived(swords.bench.player.ticksLived() + ticks);
    swords.bench.advance(ticks);
  }

  private void swing() {
    swords.bench.adapt.post(new PlayerInteractEvent(swords.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        swords.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
