package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

/** Ranged leading Herbalism, second ability: Poultice Shot turns an arrow into a crop-fed heal for pets, golems and friends. */
class PoulticeShotTest {
  private static final Id CARROT = Id.minecraft("carrot");
  private static final Id GOLDEN_CARROT = Id.minecraft("golden_carrot");
  private static final Id REGENERATION = Id.minecraft("regeneration");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private RangedMob wolf;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillHerbalism.class));
    archery = new Archery(bench);
    wolf = RangedMob.pet(bench.platform, bench.player, 0.5D, 8.5D);
    wolf.setHealth(8D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("ranged", "herbalism", AbilitySlot.SECOND, level);
  }

  private void pack(Id food, int count) {
    bench.player.inventory().addItem(new FakeItem(food, count));
  }

  private EntityDamageByEntityEvent shoot(RangedMob target) {
    return archery.hit(archery.loose(), target, 3D);
  }

  @Test
  void anArrowOnYourWolfHealsByTheCropsFoodPoints() {
    learn(1);
    pack(CARROT, 3);

    EntityDamageByEntityEvent hit = shoot(wolf);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(wolf.health()).isEqualTo(11D);
    assertThat(wolf.hasEffect(REGENERATION)).isTrue();
    assertThat(wolf.effect(REGENERATION).durationTicks()).isEqualTo(60);
  }

  @Test
  void theCropIsSpentBeforeTheHeal() {
    learn(1);
    pack(CARROT, 3);

    shoot(wolf);

    assertThat(bench.count(CARROT)).isEqualTo(2);
  }

  @Test
  void theLevelScalesTheHealAndTheRegeneration() {
    learn(3);
    pack(CARROT, 3);

    shoot(wolf);

    assertThat(wolf.health()).isEqualTo(12.5D);
    assertThat(wolf.effect(REGENERATION).durationTicks()).isEqualTo(100);
  }

  @Test
  void aGoldenCarrotHealsDouble() {
    learn(1);
    wolf.setHealth(2D);
    pack(GOLDEN_CARROT, 1);

    shoot(wolf);

    assertThat(wolf.health()).isEqualTo(14D);
  }

  @Test
  void ironStomachSuppliesHungryHipposBonusAsExtraHealth() {
    learn(1);
    bench.upgrade("herbalism", IronStomach.class, 2);
    pack(CARROT, 1);

    shoot(wolf);

    assertThat(wolf.health()).isEqualTo(8D + 3D + 4D);
  }

  @Test
  void withNoCropTheArrowDoesNeitherDamageNorHeal() {
    learn(1);

    EntityDamageByEntityEvent hit = shoot(wolf);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(wolf.health()).isEqualTo(8D);
    assertThat(wolf.hasEffect(REGENERATION)).isFalse();
  }

  @Test
  void aFarmedPetIsProtectedButCannotSpendACropOrReceiveAHeal() {
    learn(3);
    pack(CARROT, 2);
    MobOrigin.record(wolf, CreatureSpawnEvent.Reason.BREEDING);

    assertThat(shoot(wolf).isCancelled()).isTrue();
    assertThat(wolf.health()).isEqualTo(8D);
    assertThat(wolf.hasEffect(REGENERATION)).isFalse();
    assertThat(bench.count(CARROT)).isEqualTo(2);
  }

  @Test
  void aCancelledHealCannotGiveRegenerationOrBeRetriedImmediately() {
    learn(1);
    pack(CARROT, 2);
    RangedMob protectedWolf = spy(wolf);
    doReturn(0D).when(protectedWolf).regainHealth(3D, EntityRegainHealthEvent.Reason.MAGIC);

    assertThat(shoot(protectedWolf).isCancelled()).isTrue();
    assertThat(protectedWolf.health()).isEqualTo(8D);
    assertThat(protectedWolf.hasEffect(REGENERATION)).isFalse();
    assertThat(shoot(wolf).isCancelled()).isTrue();
    assertThat(bench.count(CARROT)).isEqualTo(1);
    assertThat(wolf.health()).isEqualTo(8D);
  }

  @Test
  void aWolfAtFullHealthKeepsTheCrop() {
    learn(1);
    wolf.setHealth(20D);
    pack(CARROT, 2);

    shoot(wolf);

    assertThat(bench.count(CARROT)).isEqualTo(2);
  }

  @Test
  void theHealNeverPassesTheMissingHealth() {
    learn(3);
    wolf.setHealth(19.5D);
    pack(CARROT, 1);

    shoot(wolf);

    assertThat(wolf.health()).isEqualTo(20D);
  }

  @Test
  void anotherPlayersWolfIsNotHealed() {
    learn(1);
    pack(CARROT, 2);
    RangedMob strays = RangedMob.animal(bench.platform, Id.minecraft("wolf"), 0.5D, 8.5D);
    strays.trait(EntityTrait.TAMEABLE);
    strays.setTameOwner(UUID.randomUUID());
    strays.setHealth(8D);

    EntityDamageByEntityEvent hit = shoot(strays);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(strays.health()).isEqualTo(8D);
    assertThat(bench.count(CARROT)).isEqualTo(2);
  }

  @Test
  void aHostilePlayerIsDamagedNormally() {
    learn(1);
    pack(CARROT, 2);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 8.5D)));
    rival.setHealth(8D);

    EntityDamageByEntityEvent hit = archery.hit(archery.loose(), rival, 3D);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(rival.health()).isEqualTo(8D);
    assertThat(bench.count(CARROT)).isEqualTo(2);
  }

  @Test
  void aTeammateIsHealed() {
    learn(1);
    pack(CARROT, 2);
    FakePlayer friend = bench.world.add(new FakePlayer("Friend", new Loc(bench.world, 0.5D, SignatureBench.Y, 8.5D)));
    bench.player.addTeammate(friend);
    friend.setHealth(8D);

    archery.hit(archery.loose(), friend, 3D);

    assertThat(friend.health()).isEqualTo(11D);
  }

  @Test
  void aPlayerYouMayNotHurtHereIsHealed() {
    learn(1);
    pack(CARROT, 2);
    FakePlayer friend = bench.world.add(new FakePlayer("Friend", new Loc(bench.world, 0.5D, SignatureBench.Y, 8.5D)));
    friend.setHealth(8D);
    Protector noPvp = new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                            @Nullable Id adaptation) {
        return check != ProtectionCheck.PVP;
      }
    };
    AdaptApi.protection().register(noPvp);
    try {
      archery.hit(archery.loose(), friend, 3D);
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }

    assertThat(friend.health()).isEqualTo(11D);
  }

  @Test
  void yourGolemIsHealed() {
    learn(1);
    pack(CARROT, 2);
    try (GolemFixture golems = new GolemFixture(bench)) {
      RangedMob golem = golems.golem(0.5D, 8.5D);
      golem.setHealth(10D);

      archery.hit(archery.loose(), golem, 3D);

      assertThat(golem.health()).isEqualTo(13D);
    }
  }

  @Test
  void aTargetIsMendedOnlyOnceEveryThreeSeconds() {
    learn(1);
    pack(CARROT, 3);

    shoot(wolf);
    EntityDamageByEntityEvent second = shoot(wolf);

    assertThat(second.isCancelled()).isTrue();
    assertThat(wolf.health()).isEqualTo(11D);
    assertThat(bench.count(CARROT)).isEqualTo(2);
    bench.advance(60);
    shoot(wolf);
    assertThat(wolf.health()).isEqualTo(14D);
  }

  @Test
  void aTargetTakesAtMostTheLevelCapPerMinute() {
    learn(1);
    pack(GOLDEN_CARROT, 4);
    wolf.setHealth(1D);
    shoot(wolf);
    assertThat(wolf.health()).isEqualTo(13D);

    bench.advance(60);
    wolf.setHealth(1D);
    shoot(wolf);
    assertThat(wolf.health()).isEqualTo(9D);

    bench.advance(60);
    wolf.setHealth(1D);
    shoot(wolf);
    assertThat(wolf.health()).isEqualTo(1D);
    assertThat(bench.count(GOLDEN_CARROT)).isEqualTo(2);

    bench.advance(1200);
    shoot(wolf);
    assertThat(wolf.health()).isEqualTo(13D);
  }

  @Test
  void aHigherLevelRaisesTheCap() {
    learn(3);
    pack(GOLDEN_CARROT, 4);
    wolf.setHealth(1D);

    shoot(wolf);
    bench.advance(60);
    wolf.setHealth(1D);
    shoot(wolf);
    bench.advance(60);
    wolf.setHealth(1D);
    shoot(wolf);

    assertThat(wolf.health()).isEqualTo(1D + 4D);
  }
}
