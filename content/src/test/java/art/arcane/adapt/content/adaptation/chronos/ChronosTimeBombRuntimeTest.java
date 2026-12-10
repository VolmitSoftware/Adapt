package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.item.ChronoTimeBombItem;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ChronosTimeBombRuntimeTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Bomber", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ThrownPort.class);
    adapt.close();
  }

  @Test
  void anOffHandThrowIsPaidFromTheOffHandAndKeepsTheMainHand() {
    learn(ChronosTimeBomb.class, 1);
    AdaptPorts.install(ThrownPort.class, new ThrownPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Thrown> throwItem(EntityRef thrower, ItemRef item, Loc from, Vec3 velocity, ThrownSpec spec) {
        return Optional.of(mock(Thrown.class));
      }
    });
    ItemRef sword = FakeItem.tool("diamond_sword", 1561);
    player.inventory().setMainHand(sword);
    player.inventory().setOffHand(ChronoTimeBombItem.withData());

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, null, null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(adapt.handlerFailures()).isEmpty();
    ItemRef offHand = player.inventory().offHand();
    assertThat(offHand == null || offHand.isEmpty()).isTrue();
    assertThat(player.inventory().mainHand()).isNotNull();
    assertThat(player.inventory().mainHand().type()).isEqualTo(sword.type());
  }

  @Test
  void aBombClickOnACraftingTableWithoutSneakingOpensTheTable() {
    learn(ChronosTimeBomb.class, 1);
    AdaptPorts.install(ThrownPort.class, new ThrownPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Thrown> throwItem(EntityRef thrower, ItemRef item, Loc from, Vec3 velocity, ThrownSpec spec) {
        return Optional.of(mock(Thrown.class));
      }
    });
    ItemRef bomb = ChronoTimeBombItem.withData();
    player.inventory().setMainHand(bomb);
    platform.world().set(2, 61, 0, "crafting_table");

    PlayerInteractEvent click = adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, bomb, platform.world().blockAt(2, 61, 0), BlockFace.WEST, null, UseResult.DEFAULT,
        UseResult.DEFAULT));

    assertThat(adapt.handlerFailures()).isEmpty();
    assertThat(click.useBlock()).isEqualTo(UseResult.DEFAULT);
    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
  }

  @Test
  void anAirborneVictimIsHeldWithoutBeingGivenFlightAndGetsItBackOnThaw() throws Exception {
    ChronosTimeBomb bomb = learn(ChronosTimeBomb.class, 1);
    player.setOnGround(false);
    player.setAllowFlight(false);
    player.setFlying(false);
    player.setGravity(true);
    UUID field = UUID.randomUUID();

    Method freeze = ChronosTimeBomb.class.getDeclaredMethod("freezePlayer", PlayerRef.class, UUID.class);
    freeze.setAccessible(true);
    freeze.invoke(bomb, player, field);

    assertThat(player.allowFlight()).isFalse();
    assertThat(player.isFlying()).isFalse();
    assertThat(player.hasGravity()).isFalse();

    Field frozen = ChronosTimeBomb.class.getDeclaredField("frozenPlayers");
    frozen.setAccessible(true);
    Object state = ((Map<?, ?>) frozen.get(bomb)).get(player.uuid());
    Method reconcile = ChronosTimeBomb.class.getDeclaredMethod("reconcileFrozenPlayer", PlayerRef.class,
        state.getClass(), long.class);
    reconcile.setAccessible(true);
    reconcile.invoke(bomb, player, state, System.currentTimeMillis());

    assertThat(player.hasGravity()).isTrue();
    assertThat(player.allowFlight()).isFalse();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("chronos").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
