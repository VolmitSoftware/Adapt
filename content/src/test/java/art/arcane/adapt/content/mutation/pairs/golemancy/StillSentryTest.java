package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** A holding golem at (5.5, Y, 0.5) projects a field of 5 blocks at level 1, 6 at level 2 and 8 at level 3. */
class StillSentryTest extends GolemAbilityTest {
  private static final double WALK = 0.25D;
  private static final double EPSILON = 1.0E-9D;
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillChronos.class;
  }

  @Override
  String partner() {
    return "chronos";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aHoldingGolemSlowsZombiesInItsFieldFortyPercentAtLevelOne() {
    learn(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.STAY);
    FakeLiving zombie = walker("zombie", 7.5D, 0.5D);

    pulse();

    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(WALK * 0.6D, within(EPSILON));
    assertThat(zombie.attributeValue(Attributes.ATTACK_SPEED)).isCloseTo(4D * 0.6D, within(EPSILON));
  }

  @Test
  void levelThreeSlowsSeventyPercentAndReachesEightBlocks() {
    learn(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.STAY);
    FakeLiving near = walker("zombie", 7.5D, 0.5D);
    FakeLiving edge = walker("zombie", 13D, 0.5D);

    pulse();

    assertThat(near.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(WALK * 0.3D, within(EPSILON));
    assertThat(edge.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(WALK * 0.3D, within(EPSILON));
  }

  @Test
  void aZombieBeyondTheFieldIsLeftAlone() {
    learn(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.STAY);
    FakeLiving far = walker("zombie", 12D, 0.5D);

    pulse();

    assertThat(far.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(WALK, within(EPSILON));
  }

  @Test
  void aGolemThatFollowsOrWorksProjectsNothing() {
    learn(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.FOLLOW);
    rig.golem(GolemBody.COPPER, GolemCoreType.HARVESTER, 5.5D, 3.5D).mode(GolemMode.WORK);
    FakeLiving zombie = walker("zombie", 7.5D, 0.5D);

    pulse();

    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(WALK, within(EPSILON));
  }

  @Test
  void aGuardianWorkingAGuardNodeProjectsTheField() {
    learn(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.WORK);
    guardNode(8, 0);
    FakeLiving zombie = walker("zombie", 7.5D, 0.5D);

    pulse();

    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(WALK * 0.6D, within(EPSILON));
  }

  @Test
  void aGuardianWithNoGuardNodeNearProjectsNothing() {
    learn(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.WORK);
    guardNode(60, 0);
    FakeLiving zombie = walker("zombie", 7.5D, 0.5D);

    pulse();

    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(WALK, within(EPSILON));
  }

  @Test
  void onlyTheNearestTwoGolemsProjectAtLevelOne() {
    learn(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.STAY);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 15.5D, 0.5D).mode(GolemMode.STAY);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 25.5D, 0.5D).mode(GolemMode.STAY);
    FakeLiving held = walker("zombie", 15.5D, 2.5D);
    FakeLiving free = walker("zombie", 25.5D, 2.5D);

    pulse();

    assertThat(held.attributeValue(Attributes.MOVEMENT_SPEED)).isLessThan(WALK);
    assertThat(free.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(WALK, within(EPSILON));
  }

  @Test
  void anArrowEnteringTheFieldLosesNinetyPercentAndDrops() {
    learn(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.STAY);
    FakeLiving skeleton = walker("skeleton", 7.5D, 0.5D);
    FakeProjectile arrow = rig.projectile(skeleton, "arrow");
    arrow.setGravity(false);

    pulse();

    assertThat(arrow.velocity().x()).isCloseTo(0.1D, within(EPSILON));
    bench.advance(30);
    assertThat(arrow.hasGravity()).isTrue();
    assertThat(arrow.velocity().x()).isZero();
  }

  @Test
  void aShotIsStalledOnlyOnce() {
    learn(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.STAY);
    FakeLiving skeleton = walker("skeleton", 7.5D, 0.5D);
    FakeProjectile arrow = rig.projectile(skeleton, "arrow");

    pulse();
    pulse();

    assertThat(arrow.velocity().x()).isCloseTo(0.1D, within(EPSILON));
  }

  @Test
  void aShotFromAPlayerFliesOn() {
    learn(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.STAY);
    FakeProjectile arrow = rig.projectile(bench.player, "arrow");
    arrow.moveTo(new Loc(bench.world, 6.5D, SignatureBench.Y, 0.5D));

    pulse();

    assertThat(arrow.velocity().x()).isEqualTo(1D);
  }

  @Test
  void aWitherIsSlowedFifteenPercentAndItsSkullsFlyAtFullSpeed() {
    learn(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.STAY);
    FakeLiving wither = walker("wither", 7.5D, 0.5D);
    wither.trait(EntityTrait.BOSS);
    FakeProjectile skull = rig.projectile(wither, "wither_skull");

    pulse();

    assertThat(wither.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(WALK * 0.85D, within(EPSILON));
    assertThat(skull.velocity().x()).isEqualTo(1D);
  }

  @Test
  void anEnemyPlayerInsideGetsOnlySlownessOne() {
    learn(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.STAY);
    PlayerRef stranger = bench.platform.player("Stranger", 7.5D, SignatureBench.Y, 0.5D);

    pulse();

    assertThat(stranger.effect(SLOWNESS)).isNotNull();
    assertThat(stranger.effect(SLOWNESS).amplifier()).isZero();
    assertThat(stranger.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(stranger.attributeBase(Attributes.MOVEMENT_SPEED));
  }

  @Test
  void theOwnerAndTheirGolemsAreNeverSlowed() {
    learn(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.STAY);
    PlayerRef owner = bench.player;
    bench.player.moveTo(new Loc(bench.world, 6.5D, SignatureBench.Y, 0.5D));

    pulse();

    assertThat(owner.effect(SLOWNESS)).isNull();
  }

  @Test
  void theFieldDrawsItsDomeAtTheGolemWithTheLevelsRadius() {
    learn(2);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D).mode(GolemMode.STAY);
    List<AdaptEffectEvent> cues = watchCues();

    pulse();

    assertThat(named(cues, GolemancyDeclarations.CUE_STILL_SENTRY)).hasSize(1)
        .allSatisfy((AdaptEffectEvent cue) -> assertThat(cue.args().number("radius", 0D)).isEqualTo(6D));
  }

  private FakeLiving walker(String type, double x, double z) {
    FakeLiving mob = mob(type, x, z);
    mob.setAttributeBase(Attributes.MOVEMENT_SPEED, WALK);
    mob.setAttributeBase(Attributes.ATTACK_SPEED, 4D);
    return mob;
  }

  private void guardNode(int x, int z) {
    NodeIndex index = new NodeIndex();
    NodeKey key = new NodeKey(bench.world.uid(), x, SignatureBench.Y - 1, z, BlockFace.UP);
    long generation = index.beginLoad(bench.world.uid(), key.chunkKey());
    index.completeLoad(bench.world.uid(), key.chunkKey(), generation,
        Map.of(key, NodeRecord.builder(bench.player.uuid(), NodeType.GUARD, BlockFace.UP).build()));
    rig.nodes(index);
  }

  private void pulse() {
    handler(StillSentry.class).pulse(bench.player);
    bench.advance(2);
  }
}
