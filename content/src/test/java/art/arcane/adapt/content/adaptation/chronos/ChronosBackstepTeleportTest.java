package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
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

/** A teleport by anything other than Rewind closes the Backstep, so it cannot undo a jail or arena teleport. */
class ChronosBackstepTeleportTest {
  @TempDir
  Path data;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> chronos;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
    chronos = adapt.core().getAdaptServer().getSkillRegistry().getSkill("chronos");
    PlayerSkillLine line = profile.getData().getSkillLine("chronos");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), chronos)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
    assertThat(Masteries.buy(profile.getData(), chronos, Masteries.group(chronos, Backstep.ID)))
        .isEqualTo(Masteries.Purchase.BOUGHT);
    Adaptation<?> rewind = chronos.getAdaptations().stream().filter(ChronosRewind.class::isInstance).findFirst()
        .orElseThrow();
    line.setAdaptation(rewind, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void backstepStillWorksWithoutAnOutsideTeleport() {
    press();
    player.moveTo(new Loc(world, 10.5D, 61D, 0.5D));
    press();
    press();

    assertThat(player.location().x()).isCloseTo(10.5D, within(1.0E-9D));
  }

  @Test
  void backstepClosesWhenAnotherPluginTeleportsThePlayer() {
    press();
    player.moveTo(new Loc(world, 10.5D, 61D, 0.5D));
    press();
    Loc jail = new Loc(world, 30.5D, 61D, 0.5D);
    adapt.post(new PlayerTeleportEvent(player, player.location(), jail, TeleportCause.PLUGIN));
    player.moveTo(jail);
    press();

    assertThat(player.location().x()).isCloseTo(30.5D, within(1.0E-9D));
  }

  /** The Chronos Trigger as vanilla binds it: sneak and swap hands. */
  private void press() {
    player.setSneaking(true);
    adapt.post(new PlayerSwapHandItemsEvent(player, player.inventory().mainHand(), player.inventory().offHand()));
    player.setSneaking(false);
  }
}
