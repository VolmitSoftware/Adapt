package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.discovery.ExplorersEscort;
import art.arcane.adapt.content.mutation.pairs.discovery.PointedGaze;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Golemancy: Explorer's Escort and Pointed Gaze pick the golems that can answer. */
class DiscoveryGolemPairsTest extends GolemAbilityTest {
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
    return AbilitySlot.SECOND;
  }

  @Test
  void workingGolemsDoNotCrowdAFollowingGolemOutOfTheEscort() {
    MutationAdaptation ability = bench.ability("discovery", "golemancy", AbilitySlot.SECOND, 1);
    ExplorersEscort escort = bench.handler("discovery", "golemancy", AbilitySlot.SECOND, ExplorersEscort.class);
    for (int i = 0; i < 8; i++) {
      rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D + i, 0.5D).mode(GolemMode.WORK);
    }
    GolemRig.Golem follower = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 12.5D, 0.5D).mode(GolemMode.FOLLOW);
    follower.mob().setHealth(50D);

    Outcome outcome = escort.run(new BlockUse(bench.player, ability, escort.getSlot(), 1, null, bench.player.location()));

    assertThat(outcome.landed()).isTrue();
    assertThat(follower.mob().health()).isGreaterThan(50D);
  }

  @Test
  void aGazeWithOnlyACopperGolemNearDoesNotLand() {
    MutationAdaptation ability = bench.ability("discovery", "golemancy", AbilitySlot.THIRD, 1);
    PointedGaze gaze = bench.handler("discovery", "golemancy", AbilitySlot.THIRD, PointedGaze.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 8.5D, 0.5D);

    Outcome outcome = gaze.run(new BlockUse(bench.player, ability, gaze.getSlot(), 1, zombie, bench.player.location()));

    assertThat(outcome.landed()).isFalse();
  }
}
