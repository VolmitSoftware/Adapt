package art.arcane.adapt.content.adaptation.seaborrne.upgraded;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneSurge;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTridentMastery;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTridents;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Maelstrom's and the shared trident hooks: charges, surges, returns, recall and the copied-throw guard. */
class MaelstromHooksTest {
  private static final double HIT = 8D;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Diver", 0.5D, 40D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class, SkillSwords.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("seaborne", "swords")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("seaborne"), registry.getSkill("swords"), "Tidecaller"))
        .isEqualTo(SkillMutations.Result.MUTATED);
    player.holding(FakeItem.tool("trident", 250));
    player.setVelocity(Vec3.ZERO);
  }

  @AfterEach
  void stop() {
    subscriptions.forEach(Subscription::cancel);
    SeaborneWet.forgetAll();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theChargePoolSpendsOneAtATime() {
    Maelstrom maelstrom = learn();
    int ready = maelstrom.charges(player);
    assertThat(ready).isPositive();

    assertThat(maelstrom.spendCharge(player)).isTrue();
    assertThat(maelstrom.charges(player)).isEqualTo(ready - 1);
  }

  @Test
  void aSurgeTowardIsSizedToItsDistanceAndRefusesAWall() {
    learn();
    assertThat(Maelstrom.surgeToward(player, new Vec3(1D, 0D, 0D), 2D)).isTrue();
    assertThat(player.velocity().x()).isCloseTo(2D * 0.09D, within(1.0E-9D));

    player.setVelocity(Vec3.ZERO);
    platform.world().set(1, 41, 0, "stone");
    assertThat(Maelstrom.surgeToward(player, new Vec3(1D, 0D, 0D), 2D)).isFalse();
    assertThat(player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void aSurgeToStopsShortOfItsTarget() {
    Maelstrom maelstrom = learn();

    assertThat(maelstrom.surgeTo(player, new Loc(platform.world(), 0.5D, 40D, 6.5D), 1D)).isTrue();
    assertThat(player.velocity().z()).isCloseTo(5D * 0.09D, within(1.0E-9D));
    assertThat(maelstrom.surgeTo(player, new Loc(platform.world(), 0.5D, 40D, 1D), 1D)).isFalse();
  }

  @Test
  void aSwingSurgeIsSteeredAndToldToListenersAndCreaturesItPasses() {
    learn();
    player.setSwimming(true);
    List<Vec3> headings = new ArrayList<>();
    List<PlayerRef> ended = new ArrayList<>();
    List<LivingRef> passed = new ArrayList<>();
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 0.5D, 40D, 1.0D)));
    subscriptions.add(Maelstrom.surgeDirection((PlayerRef who, Vec3 heading) -> new Vec3(0D, 0D, 1D)));
    subscriptions.add(Maelstrom.onSurge((PlayerRef who, Vec3 heading) -> headings.add(heading)));
    subscriptions.add(SeaborneSurge.onSurge(ended::add));
    subscriptions.add(Maelstrom.onSurgeHit((PlayerRef who, LivingRef hit) -> passed.add(hit)));

    adapt.post(new PlayerAnimationEvent(player, PlayerAnimationEvent.Animation.ARM_SWING));
    platform.scheduler().advance(3);

    assertThat(headings).containsExactly(new Vec3(0D, 0D, 1D));
    assertThat(player.velocity().z()).isPositive();
    assertThat(ended).containsExactly(player);
    assertThat(passed).containsExactly(zombie);
  }

  @Test
  void aTridentHitTurnsTheTridentBackAndTellsReturnListenersOnce() {
    learn();
    List<LivingRef> struck = new ArrayList<>();
    subscriptions.add(Maelstrom.onReturn((PlayerRef thrower, ProjectileRef trident, LivingRef hit, Loc at) -> struck.add(hit)));
    FakeLiving zombie = zombie();
    FakeProjectile trident = thrown(false);

    double dealt = tridentHit(trident, zombie);
    tridentHit(trident, zombie);

    assertThat(dealt).isGreaterThan(HIT);
    assertThat(struck).containsExactly(zombie);
  }

  @Test
  void aCopiedTridentGetsNoBonusAndNoReturn() {
    learn();
    List<LivingRef> struck = new ArrayList<>();
    subscriptions.add(Maelstrom.onReturn((PlayerRef thrower, ProjectileRef trident, LivingRef hit, Loc at) -> struck.add(hit)));

    assertThat(tridentHit(thrown(true), zombie())).isEqualTo(HIT);
    assertThat(struck).isEmpty();
  }

  @Test
  void recallSpeedAndBonusAreMaelstromsAndTridentMasteryWaitsForTheUpgrade() {
    SeaborneTridentMastery mastery = registry.getSkill("seaborne").getAdaptations().stream()
        .filter(SeaborneTridentMastery.class::isInstance).map(SeaborneTridentMastery.class::cast).findFirst().orElseThrow();
    assertThat(Maelstrom.tridentBonus(player)).isZero();
    assertThat(Maelstrom.recallSpeed(player)).isZero();
    assertThat(SeaborneTridents.masteryBonus(mastery, player)).isZero();

    Maelstrom maelstrom = learn();

    assertThat(Maelstrom.tridentBonus(player)).isEqualTo(maelstrom.getTridentBonus(1));
    assertThat(Maelstrom.recallSpeed(player)).isEqualTo(maelstrom.getRecallSpeed(1));
    assertThat(SeaborneTridents.masteryBonus(mastery, player)).isPositive();
    assertThat(SeaborneTridents.masteryRecallSpeed(mastery, player)).isPositive();
  }

  @Test
  void answerHitStrikesOnlyWhileWet() {
    Maelstrom maelstrom = learn();
    FakeLiving zombie = zombie();

    assertThat(maelstrom.answerHit(player, zombie, zombie.location())).isFalse();

    player.setInWater(true);
    assertThat(maelstrom.answerHit(player, zombie, zombie.location())).isTrue();
    assertThat(platform.world().lightningStrikes()).hasSize(1);
  }

  @Test
  void recallTurnsBackOnlyTheThrowersOwnTrident() {
    Maelstrom maelstrom = learn();
    List<ProjectileRef> returned = new ArrayList<>();
    subscriptions.add(Maelstrom.onReturn((PlayerRef thrower, ProjectileRef trident, LivingRef hit, Loc at) -> returned.add(trident)));
    FakeProjectile own = loose(player);
    FakeProjectile other = loose(platform.player("Other", 5.5D, 40D, 0.5D));

    assertThat(Maelstrom.recallNow(own)).isTrue();
    assertThat(maelstrom.recall(player, other)).isFalse();
    assertThat(returned).containsExactly(own);
  }

  @Test
  void returnToOwnerGivesTheTridentBackExactlyOnce() {
    FakeProjectile trident = loose(player);
    player.holding(FakeItem.empty());

    assertThat(SeaborneTridents.returnToOwner(trident, platform.player("Other", 5.5D, 40D, 0.5D))).isFalse();
    assertThat(SeaborneTridents.returnToOwner(trident, player)).isTrue();
    assertThat(SeaborneTridents.returnToOwner(trident, player)).isFalse();
    platform.scheduler().advance(1);

    assertThat(trident.isValid()).isFalse();
    assertThat(player.inventory().contains(SeaborneTridents.TRIDENT, 1)).isTrue();
  }

  @Test
  void aTridentStuckInABlockIsRecordedUntilItLeaves() {
    FakeProjectile trident = loose(player);
    platform.world().set(4, 40, 0, "stone");

    adapt.post(new ProjectileHitEvent(trident, null, platform.world().blockAt(4, 40, 0), null));
    trident.setInBlock(true);

    SeaborneTridents.Stuck stuck = SeaborneTridents.stuck(player);
    assertThat(stuck).isNotNull();
    assertThat(stuck.trident()).isSameAs(trident);
    assertThat(stuck.block().x()).isEqualTo(4);

    trident.setInBlock(false);
    assertThat(SeaborneTridents.stuck(player)).isNull();
  }

  @Test
  void aTridentIsTurnedOnlyOnce() {
    FakeProjectile trident = loose(player);

    assertThat(SeaborneTridents.markTurned(trident)).isTrue();
    assertThat(SeaborneTridents.markTurned(trident)).isFalse();
  }

  private Maelstrom learn() {
    Maelstrom maelstrom = SkillHost.of(registry.getSkill("seaborne")).getUpgrades().stream()
        .filter(Maelstrom.class::isInstance).map(Maelstrom.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("seaborne").setAdaptation(maelstrom, 1);
    return maelstrom;
  }

  private FakeLiving zombie() {
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 4.5D, 40D, 0.5D)));
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  private FakeProjectile loose(PlayerRef shooter) {
    FakeProjectile trident = platform.world().add(new FakeProjectile(SeaborneTridents.TRIDENT,
        new Loc(platform.world(), 3.5D, 41D, 0.5D)));
    trident.setShooter(shooter);
    trident.setItem(FakeItem.tool("trident", 250));
    return trident;
  }

  private FakeProjectile thrown(boolean copy) {
    FakeProjectile trident = loose(player);
    if (copy) {
      RangedProjectiles.markCopy(trident);
    }
    adapt.post(new ProjectileLaunchEvent(trident));
    return trident;
  }

  private double tridentHit(FakeProjectile trident, FakeLiving target) {
    return adapt.post(new EntityDamageByEntityEvent(target, trident, player, DamageCause.PROJECTILE,
        Id.minecraft("trident"), HIT, false, FinalDamage.IDENTITY)).damage();
  }
}
