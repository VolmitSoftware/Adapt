package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.HudGlyph;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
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
import static org.assertj.core.api.Assertions.within;

class KineticsPerpetualMotionTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillKinetics kinetics;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Runner", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("mace", 500));
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    profile = adapt.join(player);
    kinetics = (SkillKinetics) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("kinetics");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void runningFastStoresMomentumUpToTheCap() {
    masterwork();

    run(0.5D, 10);
    assertThat(kinetics.momentum(player)).isCloseTo(12.5D, within(1.0E-6D));

    run(0.5D, 200);
    assertThat(kinetics.momentum(player)).isEqualTo(100D);
  }

  @Test
  void walkingStoresNothing() {
    masterwork();

    run(0.2D, 50);

    assertThat(kinetics.momentum(player)).isZero();
  }

  @Test
  void runningStoresNothingWithoutMasterwork() {
    run(0.5D, 50);

    assertThat(kinetics.momentum(player)).isZero();
  }

  @Test
  void aMaceHitSpendsFullMomentumForSixtyPercentMoreDamage() {
    masterwork();
    run(0.5D, 200);

    EntityDamageByEntityEvent hit = adapt.post(hit(10D));

    assertThat(hit.damage()).isCloseTo(16D, within(1.0E-6D));
    assertThat(kinetics.momentum(player)).isZero();
    assertThat(adapt.post(hit(10D)).damage()).isEqualTo(10D);
  }

  @Test
  void aSwordHitKeepsTheMomentum() {
    masterwork();
    run(0.5D, 200);
    player.holding(FakeItem.tool("iron_sword", 250));

    EntityDamageByEntityEvent hit = adapt.post(hit(10D));

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(kinetics.momentum(player)).isEqualTo(100D);
  }

  @Test
  void storedMomentumShowsOnTheNativeHud() {
    RecordingHudLink link = new RecordingHudLink();
    ClientHud.install(link);
    link.grant(player.uuid(), ClientProtocol.HUD);
    masterwork();

    run(0.5D, 200);

    assertThat(link.frames()).filteredOn((ServerFrame frame) -> frame instanceof ServerFrame.HudStatus)
        .last().isInstanceOfSatisfying(ServerFrame.HudStatus.class, (ServerFrame.HudStatus status) -> {
          assertThat(status.purpose()).isEqualTo("adapt:status:kinetics.masterwork.duration");
          assertThat(status.glyph()).isEqualTo(HudGlyph.DURATION);
          assertThat(status.stacks()).isEqualTo(100);
          assertThat(status.maxStacks()).isEqualTo(100);
        });
    assertThat(player.actionBars()).noneMatch((String line) -> line.contains("Momentum"));
  }

  @Test
  void spendingMomentumClearsItFromTheNativeHud() {
    RecordingHudLink link = new RecordingHudLink();
    ClientHud.install(link);
    link.grant(player.uuid(), ClientProtocol.HUD);
    masterwork();
    run(0.5D, 200);

    adapt.post(hit(10D));

    assertThat(link.frames()).contains(new ServerFrame.HudClear("adapt:status:kinetics.masterwork.duration"));
  }

  @Test
  void storedMomentumShowsAboveTheHotbarWithoutAClient() {
    masterwork();

    run(0.5D, 200);

    assertThat(player.actionBars()).last().asString().contains("Momentum").contains("100");
  }

  @Test
  void aSpearHitSpendsTheMomentumToo() {
    masterwork();
    run(0.5D, 200);
    player.holding(FakeItem.tool("iron_spear", 250));

    EntityDamageByEntityEvent hit = adapt.post(hit(10D));

    assertThat(hit.damage()).isCloseTo(16D, within(1.0E-6D));
    assertThat(kinetics.momentum(player)).isZero();
  }

  @Test
  void aPartlyFilledStoreAddsItsShareOfTheBonus() {
    masterwork();
    run(0.5D, 10);

    EntityDamageByEntityEvent hit = adapt.post(hit(10D));

    assertThat(hit.damage()).isCloseTo(10.75D, within(1.0E-6D));
  }

  @Test
  void aFullMomentumHitPushesTheTargetAwayFromThePlayer() {
    masterwork();
    run(0.5D, 200);
    FakeLiving zombie = zombie();

    adapt.post(hit(zombie, 10D));
    platform.scheduler().advance(2);

    assertThat(zombie.velocity().x()).isCloseTo(0.6D, within(1.0E-6D));
    assertThat(zombie.velocity().z()).isCloseTo(0D, within(1.0E-6D));
  }

  @Test
  void aHitWithoutStoredMomentumPushesNothing() {
    masterwork();
    FakeLiving zombie = zombie();

    adapt.post(hit(zombie, 10D));
    platform.scheduler().advance(2);

    assertThat(zombie.velocity().x()).isZero();
  }

  @Test
  void anUnmasterworkDropsTheStoreAndItsReadout() {
    RecordingHudLink link = new RecordingHudLink();
    ClientHud.install(link);
    link.grant(player.uuid(), ClientProtocol.HUD);
    masterwork();
    run(0.5D, 200);

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("kinetics"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);

    assertThat(kinetics.momentum(player)).isZero();
    assertThat(link.frames()).contains(new ServerFrame.HudClear("adapt:status:kinetics.masterwork.duration"));
  }

  @Test
  void theReadoutRedrawsOnlyAsTheStoreMovesAStep() {
    masterwork();

    run(0.5D, 10);

    assertThat(player.actionBars()).filteredOn((String line) -> line.contains("Momentum")).hasSize(2);
  }

  private void run(double step, int moves) {
    player.setMovement(new Vec3(step, 0D, 0D));
    for (int move = 0; move < moves; move++) {
      Loc from = player.location();
      Loc to = from.add(step, 0D, 0D);
      adapt.post(new PlayerMoveEvent(player, from, to));
      player.moveTo(to);
    }
  }

  private EntityDamageByEntityEvent hit(double damage) {
    return hit(zombie(), damage);
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY);
  }

  private FakeLiving zombie() {
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), player.location().add(2D, 0D, 0D)));
    zombie.trait(EntityTrait.MONSTER);
    return zombie;
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("kinetics");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), kinetics)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
