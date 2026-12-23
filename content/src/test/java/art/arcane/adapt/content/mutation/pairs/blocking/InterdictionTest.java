package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityTeleportEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Rift, third ability: Interdiction holds teleports near a raised shield. */
class InterdictionTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "rift", SkillRift.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void anEndermanNearARaisedShieldCannotTeleport() {
    learn(1);
    raise();

    assertThat(blink("enderman", 8.5D, 40.5D).isCancelled()).isTrue();
    assertThat(blink("shulker", 40.5D, 10.5D).isCancelled()).isTrue();
    assertThat(blink("zombie", 8.5D, 40.5D).isCancelled()).isFalse();
    assertThat(blink("enderman", 18.5D, 40.5D).isCancelled()).isFalse();
  }

  @Test
  void aShieldRaisedAtABlockThatTookNoUseShowsTheRingToo() {
    learn(1);
    List<AdaptEffectEvent> rings = new ArrayList<>();
    shield.bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.ATTACH && BlockingDeclarations.CUE_INTERDICTION.equals(event.cue())) {
        rings.add(event);
      }
    });
    shield.shield();
    shield.bench.player.setBlocking(true);

    shield.bench.adapt.post(new PlayerInteractEvent(shield.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.OFF_HAND,
        shield.bench.player.inventory().offHand(), shield.bench.world.blockAt(0, Y - 1, 1), BlockFace.UP, null,
        UseResult.DENY, UseResult.DEFAULT));

    assertThat(rings).hasSize(1);
  }

  @Test
  void theTopLevelHoldsAWiderField() {
    learn(3);
    raise();

    assertThat(blink("enderman", 18.5D, 40.5D).isCancelled()).isTrue();
  }

  @Test
  void anotherPlayersPearlOrChorusLandingInsideFails() {
    learn(1);
    raise();
    FakePlayer rival = shield.bench.platform.player("Rival", 30.5D, Y, 0.5D);

    assertThat(teleport(rival, 6.5D, TeleportCause.ENDER_PEARL).isCancelled()).isTrue();
    assertThat(teleport(rival, 6.5D, TeleportCause.CHORUS_FRUIT).isCancelled()).isTrue();
    assertThat(teleport(rival, 20.5D, TeleportCause.ENDER_PEARL).isCancelled()).isFalse();
  }

  @Test
  void commandTeleportsYourOwnPearlsAndALoweredShieldPass() {
    learn(1);
    raise();
    FakePlayer rival = shield.bench.platform.player("Rival", 30.5D, Y, 0.5D);

    assertThat(teleport(rival, 6.5D, TeleportCause.COMMAND).isCancelled()).isFalse();
    assertThat(teleport(rival, 6.5D, TeleportCause.PLUGIN).isCancelled()).isFalse();
    assertThat(teleport(shield.bench.player, 6.5D, TeleportCause.ENDER_PEARL).isCancelled()).isFalse();

    shield.bench.player.setBlocking(false);
    assertThat(teleport(rival, 6.5D, TeleportCause.ENDER_PEARL).isCancelled()).isFalse();
    assertThat(blink("enderman", 8.5D, 40.5D).isCancelled()).isFalse();
  }

  @Test
  void withoutTheMutationNothingIsHeld() {
    raise();

    assertThat(blink("enderman", 8.5D, 40.5D).isCancelled()).isFalse();
  }

  private void learn(int level) {
    shield.ability(AbilitySlot.THIRD, level, Interdiction.class);
  }

  private void raise() {
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();
  }

  private EntityTeleportEvent blink(String type, double fromX, double toX) {
    FakeLiving mob = shield.bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(shield.bench.world, fromX, Y, 0.5D)));
    return shield.bench.adapt.post(new EntityTeleportEvent(mob, mob.location(), new Loc(shield.bench.world, toX, Y, 0.5D)));
  }

  private PlayerTeleportEvent teleport(PlayerRef who, double toX, TeleportCause cause) {
    return shield.bench.adapt.post(new PlayerTeleportEvent(who, who.location(), new Loc(shield.bench.world, toX, Y, 0.5D), cause));
  }
}
