package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise.ServantTestMob;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.VirtualPlayer;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Shadow Decoy draws what would hunt its owner and leaves neutral and passive mobs alone. */
class StealthShadowDecoyLureTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private StealthShadowDecoy decoys;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Shade", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class));
    profile = adapt.join(player);
    decoys = StealthShadowDecoy.of(AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("stealth"));
    profile.getData().getSkillLine("stealth").setAdaptation(decoys, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void hostileMobsAndMobsHuntingTheOwnerAreDrawn() {
    ServantTestMob zombie = mob("zombie", 6.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);
    ServantTestMob piglin = mob("piglin", -4.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);
    ServantTestMob warden = mob("warden", 8.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);
    piglin.setTarget(player);
    warden.setTarget(player);
    EntityRef decoy = decoy();

    adapt.awaitTicks(() -> drawn(zombie, decoy) && drawn(piglin, decoy) && drawn(warden, decoy), 5_000L);

    assertThat(drawn(zombie, decoy)).isTrue();
    assertThat(drawn(piglin, decoy)).isTrue();
    assertThat(drawn(warden, decoy)).isTrue();
  }

  @Test
  void neutralPassiveAndUnawareMobsAreLeftAlone() {
    ServantTestMob zombie = mob("zombie", 6.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);
    ServantTestMob piglin = mob("piglin", -4.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);
    ServantTestMob frog = mob("frog", 5.5D, EntityTrait.ANIMAL);
    ServantTestMob warden = mob("warden", 8.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);
    EntityRef decoy = decoy();

    adapt.awaitTicks(() -> drawn(zombie, decoy), 5_000L);
    long settled = System.currentTimeMillis() + 600L;
    adapt.awaitTicks(() -> System.currentTimeMillis() > settled, 5_000L);

    assertThat(drawn(zombie, decoy)).isTrue();
    assertThat(piglin.target()).isNull();
    assertThat(frog.target()).isNull();
    assertThat(warden.target()).isNull();
  }

  @Test
  void lateViewerReceivesTheCurrentHandAndItsReleaseWithoutIdleLookSpam() {
    VirtualPlayer body = mock(VirtualPlayer.class);
    PacketPlayerDecoy decoy = new PacketPlayerDecoy(body, UUID.randomUUID(), -1);
    Loc feet = player.location();
    ItemRef shield = platform.host().items().create(Id.minecraft("shield"));
    decoy.hold(Hand.OFF_HAND, shield);
    decoy.use(Hand.OFF_HAND);

    decoy.refresh(feet, null, true, List.of(player), 1, 1, 1);
    decoy.refresh(feet, null, true, List.of(player), 1, 1, 1);
    decoy.use(null);
    decoy.swing(Hand.MAIN_HAND);

    verify(body).spawn(player);
    verify(body).equipment(Map.of(Hand.OFF_HAND.slot(), shield), List.of(player));
    verify(body).useItem(Hand.OFF_HAND, true, player);
    verify(body).useItem(Hand.OFF_HAND, false, player);
    verify(body).swing(Hand.MAIN_HAND, player);
    verify(body, times(1)).look(feet.yaw(), feet.pitch(), player);
  }

  @Test
  void theDecoyStopsAtLedgesWallsLiquidsAndUnloadedChunks() {
    Loc feet = player.location();
    Vec3 step = new Vec3(0.12D, 0D, 0D);
    platform.world().set(1, 60, 0, "stone");
    assertThat(DecoyActor.safeStep(feet, step)).isTrue();
    platform.world().set(1, 62, 0, "stone");
    assertThat(DecoyActor.safeStep(feet, step)).isFalse();
    platform.world().set(1, 62, 0, "air");
    platform.world().set(1, 61, 0, "water");
    assertThat(DecoyActor.safeStep(feet, step)).isFalse();
    platform.world().set(1, 61, 0, "air");
    platform.world().set(1, 60, 0, "air");
    assertThat(DecoyActor.safeStep(feet, step)).isFalse();
    platform.world().set(1, 60, 0, "stone");
    platform.world().unloadChunk(0, 0);
    assertThat(DecoyActor.safeStep(feet, step)).isFalse();
  }

  @Test
  void submergedDecoyCanWadeButStopsAtDeepWaterAndLava() {
    Loc feet = player.location();
    Vec3 step = new Vec3(0.12D, 0D, 0D);
    platform.world().set(0, 61, 0, "water");
    platform.world().set(1, 61, 0, "water");
    platform.world().set(1, 62, 0, "water");
    platform.world().set(1, 60, 0, "stone");
    assertThat(DecoyActor.safeStep(feet, step)).isTrue();
    platform.world().set(1, 60, 0, "water");
    assertThat(DecoyActor.safeStep(feet, step)).isFalse();
    platform.world().set(1, 60, 0, "stone");
    platform.world().set(1, 61, 0, "lava");
    assertThat(DecoyActor.safeStep(feet, step)).isFalse();
  }

  @Test
  void spectatorsLookingStraightAtASneakingPlayerDoNotRevealThem() {
    FakePlayer witness = platform.player("Witness", 0.5D, 61D, -2.5D);
    adapt.join(witness);
    player.setSneaking(true);
    StealthCore core = StealthCore.of(AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("stealth"));
    assertThat(core.unseenBy(player, witness)).isFalse();
    witness.setGameMode(GameMode.SPECTATOR);
    assertThat(core.unseenBy(player, witness)).isTrue();
    witness.setGameMode(GameMode.SURVIVAL);
    assertThat(core.unseenBy(player, witness)).isFalse();
  }

  @Test
  void smokeLeavesSpectatorsUnaffected() {
    FakePlayer witness = platform.player("Witness", 0.75D, 61D, 0.5D);
    adapt.join(witness);
    witness.setGameMode(GameMode.SPECTATOR);
    StealthSmoke smoke = new StealthSmoke(decoys);
    try {
      smoke.release(player, player.location(), 3D, 1);
      adapt.awaitTicks(() -> player.hasEffect(Id.minecraft("blindness")), 2_000L);
      assertThat(player.hasEffect(Id.minecraft("blindness"))).isTrue();
      assertThat(smoke.isConcealed(witness)).isFalse();
      assertThat(witness.hasEffect(Id.minecraft("blindness"))).isFalse();
      assertThat(witness.hasEffect(Id.minecraft("invisibility"))).isFalse();
    } finally {
      smoke.close();
    }
  }

  private EntityRef decoy() {
    return decoys.spawnDecoy(decoys, player, player.location().add(3D, 0D, 0D), 400, 12D, (PlayerRef owner) -> {
    });
  }

  private ServantTestMob mob(String type, double x, EntityTrait... traits) {
    ServantTestMob mob = platform.world().add(new ServantTestMob(Id.minecraft(type), new Loc(platform.world(), x, 61D, 0.5D)));
    for (EntityTrait trait : traits) {
      mob.trait(trait);
    }
    return mob;
  }

  private static boolean drawn(ServantTestMob mob, EntityRef decoy) {
    return mob.target() != null && mob.target().uuid().equals(decoy.uuid());
  }
}
