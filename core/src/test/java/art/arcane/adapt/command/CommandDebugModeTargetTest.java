package art.arcane.adapt.command;

import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.world.AdaptDebugMode;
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

/** Debug mode makes learning free, so turning it on for someone else takes its own permission. */
class CommandDebugModeTargetTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer staff;
  private FakePlayer target;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    staff = platform.player("Staff", 0.5D, 61D, 0.5D);
    target = platform.player("Bob", 4.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    adapt.join(staff);
    adapt.join(target);
    staff.setOp(false);
    staff.grant("adapt.debug");
    CommandContext.touch(new PlayerCommandSource(staff));
  }

  @AfterEach
  void stop() {
    CommandContext.remove();
    AdaptDebugMode.setActive(staff.uuid(), false);
    AdaptDebugMode.setActive(target.uuid(), false);
    adapt.close();
  }

  @Test
  void debugOnlyCannotTurnDebugModeOnForAnotherPlayer() {
    new CommandDebug().mode("on", target);

    assertThat(AdaptDebugMode.isActive(target.uuid())).isFalse();
    assertThat(staff.messages()).anySatisfy(line -> assertThat(line).contains(CommandDebug.OTHERS_PERMISSION));
  }

  @Test
  void debugOnlyStillTogglesOwnDebugMode() {
    new CommandDebug().mode("on", null);

    assertThat(AdaptDebugMode.isActive(staff.uuid())).isTrue();
  }

  @Test
  void theOthersPermissionTurnsDebugModeOnForAnotherPlayer() {
    staff.grant(CommandDebug.OTHERS_PERMISSION);

    new CommandDebug().mode("on", target);

    assertThat(AdaptDebugMode.isActive(target.uuid())).isTrue();
  }
}
