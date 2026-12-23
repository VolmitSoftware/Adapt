package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.mutation.pairs.kinetics.KineticsCueSpy;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;

/** Kinetics adaptation cues of the effect pass: Meteor Cadence, Heavy Frame, Rubber Soul and Pikeman. */
class KineticsEffectCuesTest {
  private static final WorldRef WORLD = mock(WorldRef.class);

  @TempDir
  Path data;

  @Test
  void aDiveOpensOneMeteorAttachAndEndsItOnceOnlookersSawTheLanding() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Diver", 0.5D, 80D, 0.5D);
    TestAdapt adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      learn(adapt, adapt.join(player), KineticsMeteorCadence.class);
      player.holding(FakeItem.of("mace"));
      player.setOnGround(false);
      player.setMovement(new Vec3(0D, -0.6D, 0D));
      player.setSneaking(true);

      adapt.post(new PlayerToggleSneakEvent(player, true));
      Loc from = player.location();
      adapt.post(new PlayerMoveEvent(player, from, from.add(0D, -0.6D, 0D)));
      List<KineticsCueSpy.Sent> meteors = spy.named("meteor");

      assertThat(meteors).hasSize(1);
      assertThat(meteors.get(0).attach()).isNotNull();
      assertThat(meteors.get(0).attach().ended()).isFalse();

      player.setOnGround(true);
      adapt.post(new PlayerMoveEvent(player, from, from.add(0D, -0.1D, 0D)));
      platform.scheduler().advance(KineticsDive.ONLOOKER_LAG_TICKS - 1);

      assertThat(meteors.get(0).attach().ended()).as("onlookers still see the fall").isFalse();

      platform.scheduler().advance(1);

      assertThat(meteors.get(0).attach().ended()).isTrue();
    } finally {
      adapt.close();
    }
  }

  @Test
  void plantingSendsTheGroundsBreakSound() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Planter", 0.5D, 64D, 0.5D);
    TestAdapt adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      learn(adapt, adapt.join(player), KineticsHeavyFrame.class);
      player.holding(FakeItem.of("mace"));
      player.setSneaking(true);

      adapt.post(new PlayerToggleSneakEvent(player, true));
      List<KineticsCueSpy.Sent> planted = spy.named("planted");

      assertThat(planted).hasSize(1);
      assertThat(planted.get(0).args().id("sound", null)).isNotNull();
    } finally {
      adapt.close();
    }
  }

  @Test
  void eachBouncySurfaceLandsWithItsOwnSound() {
    assertThat(KineticsRubberSoul.landing(Id.minecraft("red_bed")))
        .isEqualTo(new KineticsRubberSoul.Landing(Id.minecraft("block.wool.fall"), 0.6D));
    assertThat(KineticsRubberSoul.landing(Id.minecraft("honey_block")))
        .isEqualTo(new KineticsRubberSoul.Landing(Id.minecraft("block.honey_block.fall"), 0.6D));
    assertThat(KineticsRubberSoul.landing(Id.minecraft("slime_block")))
        .isEqualTo(new KineticsRubberSoul.Landing(Id.minecraft("block.slime_block.fall"), 0.25D));
  }

  @Test
  void pikemanBitesAtMidHeightOnTheSpearSide() {
    Loc mob = new Loc(WORLD, 0D, 64D, 2D);
    Loc contact = KineticsImpalePin.contact(mob, new Loc(WORLD, 0D, 64D, 0D), 0.95D);

    assertThat(contact.y()).isCloseTo(64.95D, within(1.0E-9D));
    assertThat(contact.z()).isCloseTo(1.7D, within(1.0E-9D));
    assertThat(contact.x()).isCloseTo(0D, within(1.0E-9D));
  }

  private static <A extends Adaptation<?>> void learn(TestAdapt adapt, AdaptPlayer profile, Class<A> type) {
    A adaptation = adapt.core().getAdaptServer().getSkillRegistry().getSkill("kinetics").getAdaptations().stream()
        .filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("kinetics").setAdaptation(adaptation, 3);
  }
}
