package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.mutation.engine.MutationEngine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The moves the Axes and Agility ability tests share: sprint jumps, air clicks, landings and the engine cooldown. */
final class AxesAgilityRig {
  final AxesBench axes;
  final FakePlayer player;

  AxesAgilityRig(Path data) {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillAgility.class));
    player = axes.bench.player;
    player.holding(FakeItem.tool("iron_axe", 250));
  }

  void close() {
    axes.close();
  }

  /** Skyrunner at level 1, with {@code charges} mid-air charges once the player is airborne. */
  Skyrunner skyrunner(int charges) {
    Skyrunner sky = axes.bench.upgrade("agility", Skyrunner.class, 1);
    player.setOnGround(false);
    sky.setCharges(player, charges, Math.max(1, charges));
    return sky;
  }

  /** Runs on the ground and jumps while sprinting, as Air Dash's charges start. */
  void sprintJump() {
    player.setSprinting(true);
    player.setOnGround(true);
    move(0.2D);
    player.setOnGround(false);
    move(0.2D);
  }

  /** Moves {@code blocks} toward +z in one tick and reports the move. */
  void move(double blocks) {
    Loc from = player.location();
    Loc to = from.add(0D, 0D, blocks);
    player.moveTo(to);
    axes.bench.adapt.post(new PlayerMoveEvent(player, from, to));
  }

  /** A left click in the air with the held item, then a tick for the dash listeners. */
  void click() {
    axes.bench.adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    axes.bench.advance(1);
  }

  /**
   * Sprints, leaves the ground and dashes with Skyrunner. On a mutated Agility line Skyrunner replaces Air Dash, so its
   * dash is the only one the player can hold.
   */
  void dash() {
    sprintJump();
    skyrunner(1);
    click();
  }

  /** One airborne move of {@code speed} then a landing move of the same speed, and the smash ticks. */
  void land(double speed) {
    player.setOnGround(false);
    move(speed);
    player.setOnGround(true);
    move(speed);
    axes.bench.advance(3);
  }

  /** A thrown axe of the player's still in flight, or null. */
  ProjectileRef thrownAxe() {
    for (EntityRef entity : axes.bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && ball.isValid() && player.uuid().equals(ball.shooterId())) {
        return ball;
      }
    }
    return null;
  }

  /** Milliseconds left on the engine cooldown of the ability {@code id}, 0 when ready. */
  long cooldownLeft(Id id) throws ReflectiveOperationException {
    Map<String, Long> held = readyAt().get(player.uuid());
    Long at = held == null ? null : held.get(id.toString());
    return at == null ? 0L : Math.max(0L, at - System.currentTimeMillis());
  }

  /** Ends every engine cooldown the player has running. */
  void clearCooldowns() throws ReflectiveOperationException {
    readyAt().remove(player.uuid());
  }

  @SuppressWarnings("unchecked")
  private static Map<UUID, Map<String, Long>> readyAt() throws ReflectiveOperationException {
    Field field = MutationEngine.class.getDeclaredField("readyAt");
    field.setAccessible(true);
    return (Map<UUID, Map<String, Long>>) field.get(MutationEngine.current());
  }

  /** Runs {@code body} with region PvP off. */
  static void withoutPvp(Runnable body) {
    Protector noPvp = new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.PVP;
      }
    };
    AdaptApi.protection().register(noPvp);
    try {
      body.run();
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }
  }
}
