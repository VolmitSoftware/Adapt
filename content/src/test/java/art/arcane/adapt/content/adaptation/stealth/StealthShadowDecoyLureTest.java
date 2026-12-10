package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise.ServantTestMob;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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
