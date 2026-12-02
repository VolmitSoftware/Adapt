package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Axes, second ability: Storm Slam calls lightning on mobs a wet Ground Smash throws. */
class StormSlamTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillAxes.class, "axes");
  }

  @AfterEach
  void stop() {
    sea.close();
    FakeBindings.uninstall();
  }

  @Test
  void aWetSmashStrikesAMobNearby() {
    sea.ability(AbilitySlot.SECOND, 1, StormSlam.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.upgrade("axes", Worldsplitter.class, 1);
    sea.rain();
    FakeLiving zombie = sea.zombie(2D);

    smash();
    sea.bench.advance(1);

    assertThat(zombie.health()).isLessThan(20D);
    assertThat(sea.bench.world.lightningStrikes()).isNotEmpty();
  }

  @Test
  void theSlamKeyListsStormSlamAsItsOwner() {
    StormSlam ability = sea.ability(AbilitySlot.SECOND, 1, StormSlam.class);

    assertThat(SeaborneDeclarations.Bindings.STORM_SLAM.ownedBy(ability.getId())).isTrue();
  }

  @Test
  void aDrySmashCallsNoLightning() {
    sea.ability(AbilitySlot.SECOND, 3, StormSlam.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.upgrade("axes", Worldsplitter.class, 1);
    FakeLiving zombie = sea.zombie(2D);

    smash();
    sea.bench.advance(1);

    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void aSlamKeyOfItsOwnSmashesWithoutVanillaSneak() {
    sea.close();
    FakeBindings keys = FakeBindings.install();
    keys.rebind(SeaborneDeclarations.Bindings.STORM_SLAM);
    sea = new SeaBench(data.resolve("keyed"), SkillAxes.class, "axes");
    sea.ability(AbilitySlot.SECOND, 1, StormSlam.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.upgrade("axes", Worldsplitter.class, 1);
    sea.rain();
    FakeLiving zombie = sea.zombie(2D);

    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_axe", 250));
    sea.bench.player.setOnGround(false);
    keys.press(sea.bench.player, SeaborneDeclarations.Bindings.STORM_SLAM);
    sea.bench.advance(1);
    sea.bench.player.setOnGround(true);
    sea.bench.adapt.post(new PlayerMoveEvent(sea.bench.player, sea.bench.player.location(), sea.bench.player.location()));
    sea.bench.advance(1);

    assertThat(sea.bench.world.lightningStrikes()).isNotEmpty();
    assertThat(zombie.health()).isLessThan(20D);
  }

  @Test
  void vanillaSneakLeavesAReboundSmashToItsKey() {
    FakeBindings.install().rebind(SeaborneDeclarations.Bindings.STORM_SLAM);
    sea.ability(AbilitySlot.SECOND, 1, StormSlam.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.upgrade("axes", Worldsplitter.class, 1);
    sea.rain();
    sea.zombie(2D);

    smash();
    sea.bench.advance(1);

    assertThat(sea.bench.world.lightningStrikes()).isEmpty();
  }

  private void smash() {
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_axe", 250));
    sea.bench.player.setOnGround(false);
    sea.bench.player.setSneaking(true);
    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, true));
    sea.bench.player.setOnGround(true);
    sea.bench.adapt.post(new PlayerMoveEvent(sea.bench.player, sea.bench.player.location(), sea.bench.player.location()));
  }
}
