package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Swords leading Discovery, third ability: Duel Notes exposes a read creature and its kind to your damage. */
class DuelNotesTest {
  private static final double HIT = 4D;

  @TempDir
  Path data;

  private LungeBench swords;
  private SignatureBench bench;
  private final ViewerGlowPort glow = mock(ViewerGlowPort.class);

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillDiscovery.class));
    bench = swords.bench;
    when(glow.isAvailable()).thenReturn(true);
    AdaptPorts.install(ViewerGlowPort.class, glow);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerGlowPort.class);
    swords.close();
  }

  @Test
  void fourHitsExposeTheCreatureAndItsKindWithinRangeAtLevelOne() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    List<FakeLiving> kin = pack(5D, 4);
    FakeLiving far = zombie(40D);
    FakeLiving skeleton = skeleton(4D);

    chain(target, 4);

    assertThat(hit(target).damage()).isCloseTo(HIT * 1.2D, within(1.0E-9D));
    for (FakeLiving member : kin) {
      assertThat(hit(member).damage()).isCloseTo(HIT * 1.2D, within(1.0E-9D));
    }
    assertThat(hit(far).damage()).isEqualTo(HIT);
    assertThat(hit(skeleton).damage()).isEqualTo(HIT);
  }

  @Test
  void theGroupIsCappedAtFourOthersAtLevelOne() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    List<FakeLiving> kin = pack(5D, 6);

    chain(target, 4);

    long exposed = kin.stream().filter((FakeLiving member) -> hit(member).damage() > HIT).count();
    assertThat(exposed).isEqualTo(4);
  }

  @Test
  void levelThreeNeedsThreeHitsAndExposesEightOthersFartherAway() {
    learn(3);
    FakeLiving target = zombie(2.5D);
    List<FakeLiving> kin = pack(5D, 10);
    FakeLiving distant = zombie(19D);

    chain(target, 3);

    long exposed = kin.stream().filter((FakeLiving member) -> hit(member).damage() > HIT).count();
    assertThat(exposed).isEqualTo(8);
    assertThat(hit(target).damage()).isCloseTo(HIT * 1.3D, within(1.0E-9D));
    assertThat(distant).isNotNull();
  }

  @Test
  void aSlowChainStartsOver() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    FakeLiving kin = zombie(5D);

    chain(target, 2);
    bench.advance(70);
    chain(target, 2);

    assertThat(hit(kin).damage()).isEqualTo(HIT);
  }

  @Test
  void hitsOnDifferentCreaturesDoNotChain() {
    learn(1);
    FakeLiving first = zombie(2.5D);
    FakeLiving second = zombie(3.5D);
    FakeLiving kin = zombie(5D);

    for (int index = 0; index < 4; index++) {
      hit(first);
      hit(second);
    }

    assertThat(hit(kin).damage()).isEqualTo(HIT);
  }

  @Test
  void theExposureEndsAfterEightSecondsAtLevelOne() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    chain(target, 4);
    assertThat(hit(target).damage()).isGreaterThan(HIT);

    bench.advance(170);

    assertThat(hit(target).damage()).isEqualTo(HIT);
  }

  @Test
  void aPetAndAnArrowOfYoursHitExposedCreaturesHarder() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    chain(target, 4);
    DuelMob wolf = DuelMob.ally(bench.world, bench.player.uuid(), false, 1.5D, 1.5D);
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), bench.player.eyeLocation());
    arrow.setShooter(bench.player);

    double bite = strike(target, wolf, wolf).damage();
    double shot = strike(target, arrow, bench.player).damage();

    assertThat(bite).isCloseTo(HIT * 1.2D, within(1.0E-9D));
    assertThat(shot).isCloseTo(HIT * 1.2D, within(1.0E-9D));
  }

  @Test
  void aGolemOfYoursHitsExposedCreaturesHarder() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    chain(target, 4);
    DuelMob golem = DuelMob.ally(bench.world, bench.player.uuid(), true, 1.5D, 1.5D);

    assertThat(strike(target, golem, golem).damage()).isCloseTo(HIT * 1.2D, within(1.0E-9D));
  }

  @Test
  void someoneElsesDamageIsNotBoosted() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    chain(target, 4);
    FakePlayer stranger = bench.platform.player("Stranger", 4D, SignatureBench.Y, 0.5D);
    DuelMob wolf = DuelMob.ally(bench.world, stranger.uuid(), false, 1.5D, 1.5D);

    assertThat(strike(target, stranger, stranger).damage()).isEqualTo(HIT);
    assertThat(strike(target, wolf, wolf).damage()).isEqualTo(HIT);
  }

  @Test
  void whenAnExposedCreatureDiesTheExposureMovesToTheNearestOfItsKind() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    List<FakeLiving> kin = pack(5D, 5);
    chain(target, 4);
    FakeLiving spare = kin.stream().filter((FakeLiving member) -> member.location().z() > 8.5D).findFirst().orElseThrow();

    swords.kill(target);

    assertThat(hit(spare).damage()).isCloseTo(HIT * 1.2D, within(1.0E-9D));
  }

  @Test
  void theHandoffKeepsTheGroupAtItsCap() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    List<FakeLiving> kin = pack(5D, 8);
    chain(target, 4);

    swords.kill(target);

    long exposed = kin.stream().filter((FakeLiving member) -> hit(member).damage() > HIT).count();
    assertThat(exposed).isEqualTo(5);
  }

  @Test
  void aPlayerIsExposedAloneForLessFromYouOnlyAndNeverGlows() {
    learn(1);
    FakePlayer rival = bench.platform.player("Rival", 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving kin = zombie(5D);
    FakePlayer stranger = bench.platform.player("Stranger", 4D, SignatureBench.Y, 3.5D);

    for (int index = 0; index < 4; index++) {
      bench.kit.hit(bench.player, rival, HIT, false);
    }

    assertThat(bench.kit.hit(bench.player, rival, HIT, false).damage()).isCloseTo(HIT * 1.1D, within(1.0E-9D));
    assertThat(strikeBy(rival, stranger).damage()).isEqualTo(HIT);
    assertThat(hit(kin).damage()).isEqualTo(HIT);
    verify(glow, never()).setFor(any(), any(), any(), any(Rgb.class), anyInt());
  }

  @Test
  void everyExposedCreatureGlowsForYouAlone() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    List<FakeLiving> kin = pack(5D, 4);
    FakeLiving skeleton = skeleton(4D);

    chain(target, 4);

    verify(glow).setFor(any(), eq(target), eq(bench.player), any(Rgb.class), anyInt());
    for (FakeLiving member : kin) {
      verify(glow).setFor(any(), eq(member), eq(bench.player), any(Rgb.class), anyInt());
    }
    verify(glow, never()).setFor(any(), eq(skeleton), any(), any(Rgb.class), anyInt());
  }

  @Test
  void aNewReadMovesTheExposureAndLiftsTheOldOutlines() {
    learn(1);
    FakeLiving first = zombie(2.5D);
    FakeLiving firstKin = zombie(5D);
    chain(first, 4);
    FakeLiving other = skeleton(-3D);
    FakeLiving otherKin = skeleton(-5D);

    chain(other, 4);

    assertThat(hit(firstKin).damage()).isEqualTo(HIT);
    assertThat(hit(otherKin).damage()).isGreaterThan(HIT);
    verify(glow, times(1)).unset(any(), eq(firstKin.uuid()), anyInt(), eq(bench.player));
  }

  @Test
  void theOwnerSeesTheHealthOfAnExposedCreatureInTheActionBar() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    chain(target, 4);
    int before = bench.player.actionBars().size();

    hit(target);

    List<String> bars = bench.player.actionBars();
    assertThat(bars.size()).isGreaterThan(before);
    assertThat(bars.get(bars.size() - 1)).contains(" / ");
  }

  @Test
  void theReadSendsOneCueForEachExposedCreatureToTheOwner() {
    learn(1);
    FakeLiving target = zombie(2.5D);
    pack(5D, 3);
    try (SwordsCueSpy spy = new SwordsCueSpy()) {
      chain(target, 4);

      List<SwordsCueSpy.Sent> sent = spy.named("duel_notes");
      assertThat(sent).hasSize(4);
      assertThat(sent.stream().filter((SwordsCueSpy.Sent cue) -> cue.args().flag("origin")).count()).isEqualTo(1);
      assertThat(sent).allSatisfy((SwordsCueSpy.Sent cue) ->
          assertThat(cue.args().entity("viewer", null)).isEqualTo(bench.player.uuid()));
    }
  }

  @Test
  void withoutTheMutationNothingIsExposed() {
    FakeLiving target = zombie(2.5D);
    FakeLiving kin = zombie(5D);

    chain(target, 6);

    assertThat(hit(kin).damage()).isEqualTo(HIT);
  }

  private void learn(int level) {
    bench.ability("swords", "discovery", AbilitySlot.THIRD, level);
    assertThat(bench.handler("swords", "discovery", AbilitySlot.THIRD, DuelNotes.class)).isNotNull();
  }

  private EntityDamageByEntityEvent hit(LivingRef target) {
    return bench.kit.hit(bench.player, (FakeLiving) target, HIT, false);
  }

  private void chain(FakeLiving target, int hits) {
    for (int index = 0; index < hits; index++) {
      hit(target);
    }
  }

  private EntityDamageByEntityEvent strike(FakeLiving target, EntityRef direct, EntityRef causing) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, direct, causing, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), HIT, false, FinalDamage.IDENTITY));
  }

  private EntityDamageByEntityEvent strikeBy(FakePlayer victim, FakePlayer attacker) {
    return bench.kit.hit(attacker, victim, HIT, false);
  }

  private FakeLiving zombie(double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 1000D);
    zombie.setAttributeBase(Attributes.ARMOR, 0D);
    zombie.setHealth(1000D);
    return zombie;
  }

  /** {@code count} zombies in a line from {@code z} outward, one block apart. */
  private List<FakeLiving> pack(double z, int count) {
    List<FakeLiving> pack = new ArrayList<>();
    for (int index = 0; index < count; index++) {
      pack.add(zombie(z + index));
    }
    return pack;
  }

  private FakeLiving skeleton(double z) {
    FakeLiving skeleton = bench.world.add(new FakeLiving(Id.minecraft("skeleton"), new Loc(bench.world, 0.5D, SignatureBench.Y, z)));
    skeleton.setAttributeBase(Attributes.MAX_HEALTH, 1000D);
    skeleton.setAttributeBase(Attributes.ARMOR, 0D);
    skeleton.setHealth(1000D);
    return skeleton;
  }
}
