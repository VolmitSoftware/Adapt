package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Axes, first ability: Guardbreaker splits raised shields and arms the riposte. */
class GuardbreakerTest {
  private static final Id SHIELD = Id.minecraft("shield");

  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillAxes.class));
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 2.5D);
    swords.bench.player.setSprinting(true);
    swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);
    swords.learn("swords", SwordsRiposteWindow.ID, SwordsRiposteWindow.class, 1);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aLungeIntoARaisedShieldArmsTheRiposte() {
    swords.bench.ability("swords", "axes", AbilitySlot.FIRST, 1);
    assertThat(swords.bench.handler("swords", "axes", AbilitySlot.FIRST, Guardbreaker.class)).isNotNull();
    raise();

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(SwordsKit.riposteArmed(swords.bench.player)).isTrue();
  }

  @Test
  void aBlockingPlayerLosesTheShieldForTheLevelsTime() {
    swords.bench.ability("swords", "axes", AbilitySlot.FIRST, 3);
    FakePlayer blocker = swords.bench.platform.player("Blocker", 0.5D, 61D, 2.5D);
    swords.bench.adapt.join(blocker);
    blocker.setBlocking(true);

    swords.bench.kit.hit(swords.bench.player, blocker, 4D, false);
    swords.bench.advance(1);

    assertThat(blocker.cooldownTicks(SHIELD)).isEqualTo(100);
  }

  @Test
  void aSplitShieldIsLoweredSoTheFollowUpGetsThrough() {
    swords.bench.ability("swords", "axes", AbilitySlot.FIRST, 3);
    FakePlayer blocker = swords.bench.platform.player("Blocker", 0.5D, 61D, 2.5D);
    swords.bench.adapt.join(blocker);
    blocker.setBlocking(true);

    swords.bench.kit.hit(swords.bench.player, blocker, 4D, false);
    swords.bench.advance(1);

    assertThat(blocker.isBlocking()).isFalse();
  }

  @Test
  void anOpenGuardIsLeftAlone() {
    swords.bench.ability("swords", "axes", AbilitySlot.FIRST, 3);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(SwordsKit.riposteArmed(swords.bench.player)).isFalse();
  }

  @Test
  void aWalkingHitIsNoLunge() {
    swords.bench.ability("swords", "axes", AbilitySlot.FIRST, 3);
    swords.bench.player.setSprinting(false);
    raise();

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(SwordsKit.riposteArmed(swords.bench.player)).isFalse();
  }

  private void raise() {
    zombie.setHandRaised(true);
    zombie.setActiveItem(FakeItem.of("shield"));
  }
}
