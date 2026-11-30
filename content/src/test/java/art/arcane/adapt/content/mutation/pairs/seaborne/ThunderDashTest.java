package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Agility, third ability: Thunder Dash calls lightning where an Air Dash ends in rain. */
class ThunderDashTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aDashInTheRainStrikesTheMobItReaches() {
    sea.ability(AbilitySlot.THIRD, 1, ThunderDash.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.upgrade("agility", Skyrunner.class, 1);
    sea.rain();
    FakeLiving zombie = sea.zombie(1D);

    dash();

    assertThat(zombie.health()).isLessThan(20D);
  }

  @Test
  void aDryDashStrikesNothing() {
    sea.ability(AbilitySlot.THIRD, 3, ThunderDash.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.upgrade("agility", Skyrunner.class, 1);
    FakeLiving zombie = sea.zombie(1D);

    dash();

    assertThat(zombie.health()).isEqualTo(20D);
  }

  private void dash() {
    sea.bench.player.setOnGround(false);
    sea.bench.player.setVelocity(new Vec3(1D, 0.2D, 0D));
    sea.bench.adapt.post(new PlayerInteractEvent(sea.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    sea.bench.advance(3);
  }
}
