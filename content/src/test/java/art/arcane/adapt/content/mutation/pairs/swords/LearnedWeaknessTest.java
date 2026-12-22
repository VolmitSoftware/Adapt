package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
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
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;
import java.util.List;
import java.util.function.ToIntFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Swords leading Discovery, first ability: Learned Weakness makes every sword hit on a known species a critical hit. */
class LearnedWeaknessTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final Id SKELETON = Id.minecraft("skeleton");
  private static final double HIT = 4D;

  @TempDir
  Path data;

  private LungeBench swords;
  private MockedStatic<Mutations> parents;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillDiscovery.class));
    parents = mockStatic(Mutations.class, CALLS_REAL_METHODS);
    parents.when(() -> Mutations.level(any(Adaptation.class), any(ToIntFunction.class)))
        .thenAnswer((InvocationOnMock call) -> fieldNotes((Adaptation<?>) call.getArgument(0)));
    parents.when(() -> Mutations.workingLevel(any(Adaptation.class), any(PlayerRef.class)))
        .thenAnswer((InvocationOnMock call) -> fieldNotes((Adaptation<?>) call.getArgument(0)));
  }

  @AfterEach
  void stop() {
    parents.close();
    swords.close();
  }

  private static int fieldNotes(Adaptation<?> adaptation) {
    return DiscoveryFieldNotes.ID.equals(adaptation.getId()) ? 1 : 0;
  }

  @Test
  void aSpeciesWithNoCountedKillsIsHitPlain() {
    learn(3);
    FakeLiving zombie = zombie(2.5D);

    EntityDamageByEntityEvent hit = swords.bench.kit.hit(swords.bench.player, zombie, HIT, false);

    assertThat(hit.damage()).isEqualTo(HIT);
    assertThat(CritMarks.isCritical(hit)).isFalse();
    assertThat(DiscoveryFieldNotes.kills(swords.bench.player, ZOMBIE)).isZero();
  }

  @Test
  void theSeventhZombieHitIsACriticalAtLevelThreeWithNoJump() {
    learn(3);
    kills(ZOMBIE, 6);
    FakeLiving zombie = zombie(2.5D);

    EntityDamageByEntityEvent hit = swords.bench.kit.hit(swords.bench.player, zombie, HIT, false);

    assertThat(CritMarks.isCritical(hit)).isTrue();
    assertThat(hit.damage()).isCloseTo(HIT * 1.5D, within(1.0E-9D));
  }

  @Test
  void theLevelSetsHowManyKillsMakeASpeciesKnown() {
    learn(1);
    kills(ZOMBIE, 19);
    assertThat(CritMarks.isCritical(swords.bench.kit.hit(swords.bench.player, zombie(2.5D), HIT, false))).isFalse();
    kills(ZOMBIE, 1);
    assertThat(CritMarks.isCritical(swords.bench.kit.hit(swords.bench.player, zombie(2.5D), HIT, false))).isTrue();
  }

  @Test
  void levelTwoKnowsASpeciesAtTwelveKills() {
    learn(2);
    kills(ZOMBIE, 11);
    assertThat(CritMarks.isCritical(swords.bench.kit.hit(swords.bench.player, zombie(2.5D), HIT, false))).isFalse();
    kills(ZOMBIE, 1);
    assertThat(CritMarks.isCritical(swords.bench.kit.hit(swords.bench.player, zombie(2.5D), HIT, false))).isTrue();
  }

  @Test
  void anotherSpeciesIsNotKnown() {
    learn(3);
    kills(ZOMBIE, 30);
    FakeLiving skeleton = swords.bench.world.add(new FakeLiving(SKELETON,
        new Loc(swords.bench.world, 0.5D, SignatureBench.Y, 2.5D)));

    EntityDamageByEntityEvent hit = swords.bench.kit.hit(swords.bench.player, skeleton, HIT, false);

    assertThat(CritMarks.isCritical(hit)).isFalse();
    assertThat(hit.damage()).isEqualTo(HIT);
  }

  @Test
  void aPlayerIsNeverAKnownSpecies() {
    learn(3);
    kills(Id.minecraft("player"), 50);
    FakePlayer rival = swords.bench.platform.player("Rival", 2.5D, SignatureBench.Y, 0.5D);

    EntityDamageByEntityEvent hit = swords.bench.kit.hit(swords.bench.player, rival, HIT, false);

    assertThat(CritMarks.isCritical(hit)).isFalse();
    assertThat(hit.damage()).isEqualTo(HIT);
  }

  @Test
  void aHitThatIsAlreadyCriticalIsNotMultipliedAgain() {
    learn(3);
    kills(ZOMBIE, 6);

    EntityDamageByEntityEvent hit = swords.bench.kit.hit(swords.bench.player, zombie(2.5D), HIT, true);

    assertThat(hit.damage()).isCloseTo(HIT, within(1.0E-9D));
    assertThat(CritMarks.isCritical(hit)).isTrue();
  }

  @Test
  void aHitWithoutASwordIsLeftAlone() {
    learn(3);
    kills(ZOMBIE, 6);
    swords.bench.player.holding(FakeItem.tool("iron_axe", 250));

    EntityDamageByEntityEvent hit = swords.bench.kit.hit(swords.bench.player, zombie(2.5D), HIT, false);

    assertThat(hit.damage()).isEqualTo(HIT);
  }

  @Test
  void armorIsNotPiercedAtLevelOne() {
    learn(1);
    kills(ZOMBIE, 20);

    double dealt = swords.bench.kit.hit(swords.bench.player, armored(), HIT, false).damage();

    assertThat(dealt).isCloseTo(HIT * 1.5D, within(1.0E-9D));
  }

  @Test
  void aQuarterOfTheArmorIsIgnoredFromLevelTwo() {
    learn(2);
    kills(ZOMBIE, 12);
    FakeLiving armored = armored();

    double dealt = swords.bench.kit.hit(swords.bench.player, armored, HIT, false).damage();

    assertThat(dealt).isCloseTo(HIT * 1.5D * DuelHelpers.pierceMultiplier(armored, HIT * 1.5D, 0.25D), within(1.0E-9D));
    assertThat(dealt).isGreaterThan(HIT * 1.5D);
  }

  @Test
  void aKillFieldNotesCountsRaisesTheTotalAndAPlayerWithoutItCountsNothing() {
    PlayerRef player = swords.bench.player;
    assertThat(DiscoveryFieldNotes.kills(player, ZOMBIE)).isZero();

    SpeciesNotes.countKill(PlayerApi.profile(swords.bench.profile), ZOMBIE);

    assertThat(DiscoveryFieldNotes.kills(player, ZOMBIE)).isEqualTo(1);
    assertThat(DiscoveryFieldNotes.kills(player, SKELETON)).isZero();
  }

  @Test
  void aKnownHitSendsItsOwnCueWithThePierceFlag() {
    learn(2);
    kills(ZOMBIE, 12);
    FakeLiving zombie = zombie(2.5D);
    try (SwordsCueSpy spy = new SwordsCueSpy()) {
      swords.bench.kit.hit(swords.bench.player, zombie, HIT, false);

      List<SwordsCueSpy.Sent> sent = spy.named("learned_weakness");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).args().flag("pierce")).isTrue();
      assertThat(sent.get(0).fallbackParticles()).contains(Id.minecraft("enchant"), Id.minecraft("crit"));
    }
  }

  @Test
  void theSpeciesNameShowsOncePerFight() {
    learn(3);
    kills(ZOMBIE, 6);
    FakeLiving zombie = zombie(2.5D);

    swords.bench.kit.hit(swords.bench.player, zombie, HIT, false);
    swords.bench.kit.hit(swords.bench.player, zombie, HIT, false);

    assertThat(swords.bench.player.actionBars()).containsExactly("Zombie");
  }

  private void learn(int level) {
    swords.bench.ability("swords", "discovery", AbilitySlot.FIRST, level);
    assertThat(swords.bench.handler("swords", "discovery", AbilitySlot.FIRST, LearnedWeakness.class)).isNotNull();
  }

  private void kills(Id species, int count) {
    for (int index = 0; index < count; index++) {
      SpeciesNotes.countKill(PlayerApi.profile(swords.bench.profile), species);
    }
  }

  private FakeLiving zombie(double z) {
    FakeLiving zombie = MutationKit.zombie(swords.bench.world, 0.5D,
        SignatureBench.Y, z);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 1000D);
    zombie.setAttributeBase(Attributes.ARMOR, 0D);
    zombie.setHealth(1000D);
    return zombie;
  }

  private FakeLiving armored() {
    FakeLiving armored = zombie(2.5D);
    armored.setAttributeBase(Attributes.ARMOR, 10D);
    return armored;
  }
}
