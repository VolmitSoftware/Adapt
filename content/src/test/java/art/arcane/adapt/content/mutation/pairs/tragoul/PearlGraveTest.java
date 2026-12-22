package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Rift, second ability: Pearl Grave brings servants left behind by an ender pearl to the landing. */
class PearlGraveTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillRift.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aServantLeftBehindByAPearlRisesWhereYouLand() {
    bench.ability("tragoul", "rift", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "rift", AbilitySlot.SECOND, PearlGrave.class)).isNotNull();
    ServantTestRaise.ServantTestMob servant = servants.servantAt(1.5D, 0.5D);

    teleport(TeleportCause.ENDER_PEARL);

    assertThat(servant.location().blockX()).isEqualTo(20);
  }

  @Test
  void theFirstLevelCarriesOneServantAndNoServantWasRaisedMidThrow() {
    bench.ability("tragoul", "rift", AbilitySlot.SECOND, 1);
    ServantTestRaise.ServantTestMob near = servants.servantAt(1.5D, 0.5D);
    ServantTestRaise.ServantTestMob far = servants.servantAt(3.5D, 0.5D);

    teleport(TeleportCause.ENDER_PEARL);

    assertThat(near.location().blockX()).isEqualTo(20);
    assertThat(far.location().blockX()).isEqualTo(3);
  }

  @Test
  void theTopLevelCarriesThreeServantsAndLeavesAFourth() {
    bench.ability("tragoul", "rift", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob first = servants.servantAt(1.5D, 0.5D);
    ServantTestRaise.ServantTestMob second = servants.servantAt(2.5D, 0.5D);
    ServantTestRaise.ServantTestMob third = servants.servantAt(4.5D, 0.5D);
    ServantTestRaise.ServantTestMob fourth = servants.servantAt(5.5D, 0.5D);

    teleport(TeleportCause.ENDER_PEARL);

    assertThat(first.location().blockX()).isEqualTo(20);
    assertThat(second.location().blockX()).isEqualTo(20);
    assertThat(third.location().blockX()).isEqualTo(20);
    assertThat(fourth.location().blockX()).isEqualTo(5);
  }

  @Test
  void aPluginOrCommandTeleportMovesNothing() {
    bench.ability("tragoul", "rift", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.servantAt(1.5D, 0.5D);

    teleport(TeleportCause.PLUGIN);
    teleport(TeleportCause.COMMAND);

    assertThat(servant.location().blockX()).isEqualTo(1);
  }

  @Test
  void aServantAlreadyByTheLandingOrHoldingAPostStays() {
    bench.ability("tragoul", "rift", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob close = servants.servantAt(18.5D, 0.5D);
    ServantTestRaise.ServantTestMob posted = servants.servantAt(1.5D, 0.5D);
    servants.pack.order(posted, ServantOrder.hold(new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));

    teleport(TeleportCause.ENDER_PEARL);

    assertThat(close.location().blockX()).isEqualTo(18);
    assertThat(posted.location().blockX()).isEqualTo(1);
  }

  @Test
  void aServantOutOfCarryRangeStays() {
    bench.ability("tragoul", "rift", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.servantAt(-30.5D, 0.5D);

    teleport(TeleportCause.ENDER_PEARL);

    assertThat(servant.location().blockX()).isEqualTo(-31);
  }

  @Test
  void aSecondPearlInsideTheCooldownMovesNothing() {
    bench.ability("tragoul", "rift", AbilitySlot.SECOND, 1);
    PearlGrave grave = bench.handler("tragoul", "rift", AbilitySlot.SECOND, PearlGrave.class);
    servants.servantAt(1.5D, 0.5D);
    teleport(TeleportCause.ENDER_PEARL);
    ServantTestRaise.ServantTestMob next = servants.servantAt(2.5D, 0.5D);

    teleport(TeleportCause.ENDER_PEARL);

    assertThat(bench.ready(grave)).isFalse();
    assertThat(next.location().blockX()).isEqualTo(2);
  }

  private void teleport(TeleportCause cause) {
    Loc from = new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    Loc to = new Loc(bench.world, 20.5D, SignatureBench.Y, 0.5D);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerTeleportEvent(bench.player, from, to, cause));
  }
}
