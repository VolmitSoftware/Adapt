package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MagnetGatherersTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillRift.class;
  }

  @Override
  String partner() {
    return "rift";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aWorkingGathererPullsNearbyDropsToItself() {
    learn(1);
    MagnetGatherers magnet = handler(MagnetGatherers.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeItemEntity drop = bench.world.add(new FakeItemEntity(new Loc(bench.world, 6.5D, SignatureBench.Y, 0.5D), FakeItem.of("cobblestone")));

    magnet.pulse(bench.player);
    bench.advance(2);

    assertThat(drop.velocity().x()).isNegative();
  }

  @Test
  void dropsOutOfReachStayPut() {
    learn(1);
    MagnetGatherers magnet = handler(MagnetGatherers.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeItemEntity drop = bench.world.add(new FakeItemEntity(new Loc(bench.world, 12.5D, SignatureBench.Y, 0.5D), FakeItem.of("cobblestone")));

    magnet.pulse(bench.player);
    bench.advance(2);

    assertThat(drop.velocity().x()).isZero();
  }

  @Test
  void aPullOpensOneFoldTowardTheDropsWithAtMostFourThreads() {
    learn(1);
    MagnetGatherers magnet = handler(MagnetGatherers.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    for (int index = 0; index < 6; index++) {
      bench.world.add(new FakeItemEntity(new Loc(bench.world, 6.5D, SignatureBench.Y, 0.5D + index * 0.1D), FakeItem.of("cobblestone")));
    }
    List<AdaptEffectEvent> cues = watchCues();

    magnet.pulse(bench.player);
    bench.advance(2);

    assertThat(named(cues, GolemancyDeclarations.CUE_MAGNET_PULL)).singleElement().satisfies((AdaptEffectEvent pull) -> {
      assertThat(pull.args().vector("i3", null)).isNotNull();
      assertThat(pull.args().vector("i4", null)).isNull();
      assertThat(pull.args().vector("direction", null).x()).isGreaterThan(0.9D);
      assertThat(pull.args().flag("fresh")).isTrue();
    });
  }

  @Test
  void theSameDropsPulledAgainAreNoLongerFresh() {
    learn(1);
    MagnetGatherers magnet = handler(MagnetGatherers.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    bench.world.add(new FakeItemEntity(new Loc(bench.world, 6.5D, SignatureBench.Y, 0.5D), FakeItem.of("cobblestone")));
    List<AdaptEffectEvent> cues = watchCues();

    magnet.pulse(bench.player);
    bench.advance(2);
    magnet.pulse(bench.player);
    bench.advance(2);

    List<AdaptEffectEvent> pulls = named(cues, GolemancyDeclarations.CUE_MAGNET_PULL);
    assertThat(pulls).hasSize(2);
    assertThat(pulls.get(1).args().flag("fresh")).isFalse();
  }

  @Test
  void nothingToPullShowsNothing() {
    learn(1);
    MagnetGatherers magnet = handler(MagnetGatherers.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    List<AdaptEffectEvent> cues = watchCues();

    magnet.pulse(bench.player);
    bench.advance(2);

    assertThat(named(cues, GolemancyDeclarations.CUE_MAGNET_PULL)).isEmpty();
  }
}
