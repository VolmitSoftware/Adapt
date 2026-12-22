package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The sword kit calls the pair abilities make on the base sword adaptations. */
class SwordsKitHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Duelist", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void armRiposteArmsOnlyForAPlayerWithTheWindowAndKeepsALongerOne() {
    assertThat(SwordsKit.armRiposte(player, 1_000L)).isFalse();

    SwordsRiposteWindow riposte = SwordsKit.riposteWindow();
    profile.getData().getSkillLine("swords").setAdaptation(riposte, 1);
    long before = System.currentTimeMillis();
    assertThat(SwordsKit.armRiposte(player, 60_000L)).isTrue();
    long until = riposte.riposteUntil.get(player.uuid());
    assertThat(SwordsKit.armRiposte(player, 1_000L)).isTrue();

    assertThat(until).isGreaterThanOrEqualTo(before + 60_000L);
    assertThat(riposte.riposteUntil.get(player.uuid())).isEqualTo(until);
  }

  @Test
  void bleedingFromIsFalseForACreatureNobodyMadeBleed() {
    FakeLiving target = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    target.trait(EntityTrait.MONSTER);

    assertThat(SwordsKit.bleedingFrom(target, player)).isFalse();
  }

  @Test
  void applyOnHitLaysNothingForAHitThatDealtNoDamage() {
    FakeLiving target = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    target.trait(EntityTrait.MONSTER);

    SwordsKit.applyOnHit(player, target, FakeItem.tool("iron_sword", 250), 0D, true);

    assertThat(target.fireTicks()).isZero();
  }

  @Test
  void dashSlidesAlongTheGroundTowardTheTargetAndNeverBackwardForNegativeBlocks() {
    FakeLiving ahead = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 5.5D, 70D, 0.5D));

    Vec3 toward = LungeHelpers.dash(player, ahead, 4D);

    assertThat(toward.y()).isZero();
    assertThat(toward.x()).isPositive();
    assertThat(toward.length()).isCloseTo(4D * (1D - 0.546D), within(1.0E-9D));
    assertThat(LungeHelpers.dash(player, ahead, -2D).length()).isZero();
  }

  @Test
  void blinkMovesThePlayerOnlyWhenTheOwnerAdmitsTheArrival() {
    Adaptation<?> owner = SwordsKit.riposteWindow();
    Loc destination = new Loc(platform.world(), 3.5D, 61D, 0.5D);

    boolean moved = LungeHelpers.blink(owner, LungeHelpers.BLINK, player, destination);

    assertThat(player.location().distance(destination) < 1.0E-6D).isEqualTo(moved);
  }
}
