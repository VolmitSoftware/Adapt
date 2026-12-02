package art.arcane.adapt.content.adaptation.seaborrne.upgraded;

import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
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

/** Maelstrom's surge on a client that reports its binding. */
class MaelstromSurgeKeyTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private FakeBindings keys;

  @BeforeEach
  void start() {
    keys = FakeBindings.install();
    platform = TestPlatform.builder(data).build();
    player = platform.player("Diver", 0.5D, 40D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class, SkillSwords.class));
    AdaptPlayer profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("seaborne", "swords")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("seaborne"), registry.getSkill("swords"), "Tidecaller"))
        .isEqualTo(SkillMutations.Result.MUTATED);
    Maelstrom maelstrom = SkillHost.of(registry.getSkill("seaborne")).getUpgrades().stream()
        .filter(Maelstrom.class::isInstance).map(Maelstrom.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("seaborne").setAdaptation(maelstrom, 1);
    player.setSwimming(true);
    player.holding(FakeItem.tool("trident", 250));
    player.setVelocity(Vec3.ZERO);
  }

  @AfterEach
  void stop() {
    adapt.close();
    FakeBindings.uninstall();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void onTheAttackKeyTheSwingStillSurgesAndThePressAddsNothing() {
    keys.press(player, SeaborneDeclarations.Bindings.MAELSTROM_SURGE);
    platform.scheduler().advance(1);
    assertThat(player.velocity()).isEqualTo(Vec3.ZERO);

    adapt.post(new PlayerAnimationEvent(player, PlayerAnimationEvent.Animation.ARM_SWING));
    assertThat(player.velocity().lengthSquared()).isGreaterThan(0D);
  }

  @Test
  void reboundTheKeySurgesEvenFacingABlockAndTheSwingDoesNot() {
    keys.rebind(SeaborneDeclarations.Bindings.MAELSTROM_SURGE);
    platform.world().set(0, 41, 3, "stone");

    adapt.post(new PlayerAnimationEvent(player, PlayerAnimationEvent.Animation.ARM_SWING));
    assertThat(player.velocity()).isEqualTo(Vec3.ZERO);

    keys.press(player, SeaborneDeclarations.Bindings.MAELSTROM_SURGE);
    platform.scheduler().advance(1);
    assertThat(player.velocity().lengthSquared()).isGreaterThan(0D);
  }
}
