package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Golemancy leading Discovery, third ability: ambushers and studied species are read and met by a golem. */
class WatchfulFramesTest extends GolemAbilityTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id ZOMBIE = Id.minecraft("zombie");

  private final List<UUID> outlined = new CopyOnWriteArrayList<>();

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillDiscovery.class;
  }

  @Override
  String partner() {
    return "discovery";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @BeforeEach
  void ports() {
    AdaptPorts.install(MarkPort.class, new MarkPort() {
      @Override
      public boolean renders(PlayerRef viewer) {
        return true;
      }

      @Override
      public boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style, int ticks) {
        outlined.add(entity.uuid());
        return true;
      }
    });
  }

  @AfterEach
  void release() {
    AdaptPorts.uninstall(MarkPort.class);
  }

  @Test
  void aSkeletonTargetingYouFromBehindGlowsAndAGolemGoesForIt() {
    WatchfulFrames frames = ready(1);
    FakeLiving skeleton = mob("skeleton", 0.5D, -12.5D);
    GolemRig.Golem golem = golem(2.5D);
    List<AdaptEffectEvent> cues = watchCues();

    targets(skeleton);
    bench.advance(2);

    assertThat(outlined).contains(skeleton.uuid());
    verify(rig.brain).command(eq(skeleton), anyLong());
    assertThat(golem.mob().target()).isSameAs(skeleton);
    assertThat(golem.mob().hasEffect(SPEED)).isTrue();
    assertThat(golem.mob().effect(SPEED).amplifier()).isEqualTo(1);
    assertThat(named(cues, GolemancyDeclarations.CUE_WATCHFUL_FRAMES)).hasSize(1);
    assertThat(frames.cooldownMillis(1)).isZero();
  }

  @Test
  void aCreatureInPlainViewThatYouHaveNotStudiedIsLeftAlone() {
    ready(1);
    FakeLiving zombie = mob("zombie", 0.5D, 10.5D);
    golem(2.5D);

    targets(zombie);
    bench.advance(2);

    assertThat(outlined).doesNotContain(zombie.uuid());
  }

  @Test
  void aStudiedZombieInPlainViewWithinThirtyTwoBlocksIsFlagged() {
    ready(1);
    bench.upgrade("discovery", ExplorersLuck.class, 1);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), ZOMBIE, 0.15D, 100D);
    FakeLiving near = mob("zombie", 0.5D, 25.5D);

    targets(near);
    bench.advance(2);

    assertThat(outlined).contains(near.uuid());
  }

  @Test
  void aStudiedZombieBeyondThirtyTwoBlocksIsNotFlaggedInPlainView() {
    ready(1);
    bench.upgrade("discovery", ExplorersLuck.class, 1);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), ZOMBIE, 0.15D, 100D);
    FakeLiving far = mob("zombie", 0.5D, 40.5D);

    targets(far);
    bench.advance(2);

    assertThat(outlined).doesNotContain(far.uuid());
  }

  @Test
  void theSameCreatureIsFlaggedOnlyOncePerTenSeconds() {
    ready(1);
    FakeLiving skeleton = mob("skeleton", 0.5D, -12.5D);
    List<AdaptEffectEvent> cues = watchCues();

    targets(skeleton);
    targets(skeleton);
    bench.advance(2);

    assertThat(named(cues, GolemancyDeclarations.CUE_WATCHFUL_FRAMES)).hasSize(1);
  }

  @Test
  void playersAreNeverRevealed() {
    ready(3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, -12.5D);

    bench.adapt.post(new EntityTargetEvent(rival, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
    bench.advance(2);

    assertThat(outlined).doesNotContain(rival.uuid());
  }

  @Test
  void aGolemTwentyBlocksOutIsTooFarAtLevelOne() {
    WatchfulFrames frames = ready(1);
    FakeLiving skeleton = mob("skeleton", 0.5D, -12.5D);
    GolemRig.Golem golem = golem(2.5D);
    golem.mob().moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, -20.5D));

    targets(skeleton);
    bench.advance(2);

    assertThat(golem.mob().target()).isNull();
    verify(rig.brain, never()).command(eq(skeleton), anyLong());
    assertThat(WatchfulFrames.byLevel(frames.getConfig().radiusByLevel, 1)).isEqualTo(16D);
  }

  @Test
  void aGolemTwentyBlocksOutAnswersAtLevelThree() {
    ready(3);
    FakeLiving skeleton = mob("skeleton", 0.5D, -12.5D);
    GolemRig.Golem golem = golem(2.5D);
    golem.mob().moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, -20.5D));

    targets(skeleton);
    bench.advance(2);

    assertThat(golem.mob().target()).isSameAs(skeleton);
  }

  @Test
  void aCreeperThatClosesInIsShovedFourBlocksByTheNearestGolem() {
    WatchfulFrames frames = ready(1);
    FakeLiving creeper = mob("creeper", 0.5D, 9.5D);
    golem(8.5D);
    targets(creeper);
    bench.advance(2);

    creeper.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 3.5D));
    frames.poll(bench.player);
    bench.advance(2);

    assertThat(creeper.velocity().z()).isGreaterThan(0.3D);
    assertThat(creeper.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void aCreeperOutsideFourBlocksIsNotShoved() {
    WatchfulFrames frames = ready(1);
    FakeLiving creeper = mob("creeper", 0.5D, 9.5D);
    golem(8.5D);
    targets(creeper);
    bench.advance(2);

    frames.poll(bench.player);
    bench.advance(2);

    assertThat(creeper.velocity().length()).isZero();
  }

  @Test
  void levelThreeHalvesACreeperBlastNearYouAndLowerLevelsDoNot() {
    ready(3);
    FakeLiving creeper = mob("creeper", 0.5D, 3.5D);

    double softened = blast(creeper, 8D);

    assertThat(softened).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void levelTwoTakesTheBlastInFull() {
    ready(2);
    FakeLiving creeper = mob("creeper", 0.5D, 3.5D);

    assertThat(blast(creeper, 8D)).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aBlastFromBeyondSixBlocksIsNotSoftened() {
    ready(3);
    FakeLiving creeper = mob("creeper", 0.5D, 9.5D);

    assertThat(blast(creeper, 8D)).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void withoutTheMutationNothingHappens() {
    FakeLiving skeleton = mob("skeleton", 0.5D, -12.5D);
    mutateOnly();
    golem(2.5D);

    targets(skeleton);
    bench.advance(2);

    assertThat(outlined).doesNotContain(skeleton.uuid());
  }

  private WatchfulFrames ready(int level) {
    learn(level);
    bench.upgrade("discovery", Omniscience.class, 1);
    return handler(WatchfulFrames.class);
  }

  private void targets(FakeLiving mob) {
    bench.adapt.post(new EntityTargetEvent(mob, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }

  private GolemRig.Golem golem(double z) {
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, z);
    when(golem.state().mode()).thenReturn(GolemMode.FOLLOW);
    return golem;
  }

  private double blast(FakeLiving creeper, double amount) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, creeper, creeper, DamageCause.ENTITY_EXPLOSION,
        Id.minecraft("explosion"), amount, false, FinalDamage.IDENTITY)).damage();
  }
}
