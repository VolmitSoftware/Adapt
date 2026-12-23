package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.KeyListener;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.client.server.hud.AbilityGlyphs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.HudGlyph;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.notification.HudPort;
import art.arcane.adapt.pack.hud.HudPlacement;
import art.arcane.adapt.pack.hud.PackHudPort;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ChronosStopTheClockTest {
  private static final Vec3 INCOMING = new Vec3(-1.5D, 0D, 0D);

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillChronos chronos;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Warden", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
    chronos = (SkillChronos) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void anAirClickWithTheBottleSpendsTwentyStoredSeconds() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));

    airClick();

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void aSecondStopInsideTheCooldownSpendsNothing() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(60D));

    airClick();
    airClick();

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(40D, within(1.0E-6D));
  }

  @Test
  void aBottleShortOfTheCostStopsNothing() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(19D));

    assertThat(chronos.stopTheClock(player)).isFalse();
    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(19D, within(1.0E-6D));
  }

  @Test
  void theKeyPaysFromABottleCarriedAnywhere() {
    masterwork();
    player.inventory().setItem(20, ChronoTimeBottle.withStoredSeconds(25D));

    assertThat(chronos.stopTheClock(player)).isTrue();
    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().item(20))).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void anAirClickDoesNothingWithoutMasterwork() {
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));

    airClick();

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(30D, within(1.0E-6D));
  }

  @Test
  void aStopShowsItsCooldownOnTheNativeHud() {
    RecordingHudLink link = new RecordingHudLink();
    ClientHud.install(link);
    link.grant(player.uuid(), ClientProtocol.HUD);
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));

    airClick();

    assertThat(link.frames()).filteredOn((ServerFrame frame) -> frame instanceof ServerFrame.HudStatus)
        .last().isInstanceOfSatisfying(ServerFrame.HudStatus.class, (ServerFrame.HudStatus status) -> {
          assertThat(status.purpose()).isEqualTo("adapt:status:chronos.masterwork.cooldown");
          assertThat(status.glyph()).isEqualTo(HudGlyph.COOLDOWN);
          assertThat(status.skillId()).isEqualTo("adapt:chronos");
          assertThat(status.durationMillis()).isEqualTo(chronos.getConfig().masterworkStopCooldownMillis);
        });
  }

  @Test
  void aStopShowsItsCooldownOnThePackHud() throws ReflectiveOperationException {
    List<String> sent = new CopyOnWriteArrayList<>();
    PackHudPort pack = new PackHudPort(HudPort.NONE, (PlayerRef viewer) -> viewer.uuid().equals(player.uuid()),
        (PlayerRef viewer) -> HudPlacement.HOTBAR, (PlayerRef viewer) -> PageTone.LIGHT,
        (String sprite) -> sprite.contains("chronos") ? "[chronos]" : null, (String legacy) -> legacy,
        (int level) -> "Lv " + level, System::currentTimeMillis,
        (PlayerRef viewer, Runnable task, int delayTicks, Runnable retired) -> true,
        (PlayerRef viewer, String markup) -> sent.add(markup));
    Field installed = AdaptHud.class.getDeclaredField("pack");
    installed.setAccessible(true);
    installed.set(null, pack);
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));

    airClick();

    assertThat(sent).last().asString().contains("[chronos]");
  }

  @Test
  void aStopInsideTheCooldownSaysWhenItIsReady() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(60D));

    airClick();
    airClick();

    assertThat(player.actionBars()).last().asString().contains("Stop the Clock").contains("ready in");
  }

  @Test
  void aStopWithNoBottleFullEnoughSaysWhatItCosts() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(19D));

    airClick();

    assertThat(player.actionBars()).last().asString().contains("Stop the Clock").contains("20");
  }

  @Test
  void theAirUseThatFollowsABottleClickOnAnAnimalStopsNothing() {
    masterwork();
    FakeLiving calf = calf();
    player.holding(ChronoTimeBottle.withStoredSeconds(60D));

    adapt.post(new PlayerInteractEntityEvent(player, calf, Hand.MAIN_HAND, new Vec3(0D, 0.5D, 0D)));
    platform.scheduler().advance(1);
    // Read after the wait: the bottle refills by the real clock.
    double afterCalf = ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand());
    airClick();

    assertThat(afterCalf).isLessThan(60D);
    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isEqualTo(afterCalf);
  }

  @Test
  void aFreshAirClickAfterABottleClickOnAnAnimalStopsTheClock() {
    masterwork();
    FakeLiving calf = calf();
    player.holding(ChronoTimeBottle.withStoredSeconds(60D));

    adapt.post(new PlayerInteractEntityEvent(player, calf, Hand.MAIN_HAND, new Vec3(0D, 0.5D, 0D)));
    platform.scheduler().advance((int) (UseDebounce.REPEAT_TICKS + UseDebounce.LATE_TICKS) + 1);
    // Read after the wait: the bottle refills by the real clock.
    double afterCalf = ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand());
    airClick();

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(afterCalf - 20D, within(1.0E-6D));
  }

  /** A baby cow beside the player, with Time in a Bottle learned so the bottle ages it. */
  private FakeLiving calf() {
    for (Adaptation<?> adaptation : chronos.getAdaptations()) {
      if (adaptation instanceof ChronosTimeInABottle bottle) {
        profile.getData().getSkillLine("chronos").setAdaptation(bottle, 5);
      }
    }
    FakeLiving calf = platform.world().add(new FakeLiving(Id.minecraft("cow"), new Loc(platform.world(), 2.5D, 61D, 0.5D)));
    platform.host().animals().setAge(calf, -24_000);
    return calf;
  }

  private void airClick() {
    ItemRef bottle = player.inventory().mainHand();
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bottle, null, null, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
  }

  @Test
  void anUnmasterworkForgetsTheStopsCooldownSoARoundTripStopsAgain() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(60D));
    airClick();

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("chronos"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    airClick();
    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(40D, within(1.0E-6D));

    masterwork();
    airClick();

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(20D, within(1.0E-6D));
  }

  @Test
  void aStopFreezesCreaturesAndProjectilesWithinItsRadiusOnly() {
    masterwork();
    FakeLiving near = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 4.5D, 61D, 0.5D)));
    FakeLiving far = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 12.5D, 61D, 0.5D)));
    FakeProjectile held = arrow(3.5D);
    FakeProjectile flying = arrow(12.5D);
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));

    airClick();
    adapt.awaitTicks(() -> held.velocity().lengthSquared() == 0D
        && near.attributeValue(Attributes.MOVEMENT_SPEED) < 1D, 5_000L);

    assertThat(held.hasGravity()).isFalse();
    assertThat(near.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.1D, within(1.0E-9D));
    assertThat(near.attributeValue(Attributes.JUMP_STRENGTH)).isZero();
    assertThat(flying.velocity()).isEqualTo(INCOMING);
    assertThat(flying.hasGravity()).isTrue();
    assertThat(far.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
    assertThat(far.attributeValue(Attributes.JUMP_STRENGTH)).isEqualTo(1D);
  }

  @Test
  void theFreezeLiftsOnceItsTimeIsUp() {
    chronos.getConfig().masterworkStopMillis = 600L;
    masterwork();
    FakeProjectile held = arrow(3.5D);
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));
    long stoppedAt = System.currentTimeMillis();

    airClick();
    adapt.awaitTicks(() -> held.velocity().lengthSquared() == 0D, 5_000L);
    adapt.awaitTicks(held::hasGravity, 5_000L);

    assertThat(System.currentTimeMillis() - stoppedAt).isGreaterThanOrEqualTo(600L);
    assertThat(held.velocity()).isEqualTo(INCOMING);
  }

  @Test
  void anAirClickWithABlockInReachStopsNothing() {
    masterwork();
    Loc eye = player.eyeLocation();
    BlockPos ahead = eye.position().add(eye.direction().multiply(3D)).toBlockPos();
    platform.world().set(ahead.x(), ahead.y(), ahead.z(), "stone");
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));

    airClick();

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(30D, within(1.0E-6D));
  }

  @Test
  void theClockStopsAgainOnceTheCooldownEnds() {
    chronos.getConfig().masterworkStopCooldownMillis = 200L;
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(60D));
    long stoppedAt = System.currentTimeMillis();
    airClick();
    airClick();
    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(40D, within(1.0E-6D));

    adapt.awaitTicks(() -> System.currentTimeMillis() - stoppedAt > 200L, 5_000L);
    airClick();

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(20D, within(1.0E-6D));
  }

  @Test
  void itsKeyStopsTheClockOnceMasterworked() {
    Keys keys = new Keys();
    restartWith(keys);
    player.inventory().setItem(20, ChronoTimeBottle.withStoredSeconds(25D));

    keys.press(player, ChronosDeclarations.STOP_THE_CLOCK);
    platform.scheduler().advance(1);
    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().item(20))).isCloseTo(25D, within(1.0E-6D));

    masterwork();
    keys.press(player, ChronosDeclarations.STOP_THE_CLOCK);
    platform.scheduler().advance(1);

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().item(20))).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void aStopsCooldownIsShownWhenTheClientConnectsLater() {
    AbilityGlyphs.forgetAll();
    RecordingHudLink link = new RecordingHudLink();
    ClientHud.install(link);
    try {
      masterwork();
      player.holding(ChronoTimeBottle.withStoredSeconds(30D));
      airClick();
      assertThat(link.frames()).noneMatch((ServerFrame frame) -> frame instanceof ServerFrame.HudStatus);

      link.grant(player.uuid(), ClientProtocol.HUD);
      AbilityGlyphs.replay(player.uuid());

      assertThat(link.frames()).filteredOn((ServerFrame frame) -> frame instanceof ServerFrame.HudStatus)
          .singleElement().isInstanceOfSatisfying(ServerFrame.HudStatus.class, (ServerFrame.HudStatus status) -> {
            assertThat(status.purpose()).isEqualTo("adapt:status:chronos.masterwork.cooldown");
            assertThat(status.glyph()).isEqualTo(HudGlyph.COOLDOWN);
            assertThat(status.durationMillis()).isEqualTo(chronos.getConfig().masterworkStopCooldownMillis);
          });
    } finally {
      ClientHud.uninstall();
    }
  }

  private FakeProjectile arrow(double x) {
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), x, 62D, 0.5D)));
    arrow.setGravity(true);
    arrow.setVelocity(INCOMING);
    return arrow;
  }

  /** Starts Adapt again with {@code keys} as the binding port, which the skill subscribes to as it starts. */
  private void restartWith(Keys keys) {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
    AdaptPorts.install(BindingPort.class, keys);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
    chronos = (SkillChronos) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos");
  }

  /** A modded server's binding port: a test presses a binding's key for a player. */
  private static final class Keys implements BindingPort {
    private final Map<Id, List<KeyListener>> listeners = new ConcurrentHashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public Subscription onKey(Binding binding, KeyListener listener) {
      List<KeyListener> heard = listeners.computeIfAbsent(binding.id(), (Id added) -> new CopyOnWriteArrayList<>());
      heard.add(listener);
      return () -> heard.remove(listener);
    }

    void press(PlayerRef player, Binding binding) {
      for (KeyListener listener : listeners.getOrDefault(binding.id(), List.of())) {
        listener.key(player, KeyEdge.PRESS);
      }
    }
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("chronos");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), chronos)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
