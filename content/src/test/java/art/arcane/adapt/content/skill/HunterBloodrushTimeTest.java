package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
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

class HunterBloodrushTimeTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillHunter hunter;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Hunter", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillHunter.class));
    profile = adapt.join(player);
    hunter = (SkillHunter) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("hunter");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void bloodrushRunsOutAfterItsTime() throws InterruptedException {
    masterwork();
    hunter.getConfig().masterworkRushMillis = 1L;

    adapt.post(hurt());
    Thread.sleep(5L);

    assertThat(hunter.bloodrush(player)).isZero();
  }

  @Test
  void hittingBackRefreshesTheBloodrush() throws InterruptedException {
    masterwork();
    hunter.getConfig().masterworkRushMillis = 400L;
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), player.location().add(2D, 0D, 0D)));

    adapt.post(hurt());
    Thread.sleep(250L);
    adapt.post(new EntityDamageByEntityEvent(zombie, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));
    Thread.sleep(250L);

    assertThat(hunter.bloodrush(player)).isEqualTo(1);
  }

  @Test
  void withoutAHitBackTheBloodrushRunsOutOnTime() throws InterruptedException {
    masterwork();
    hunter.getConfig().masterworkRushMillis = 400L;

    adapt.post(hurt());
    Thread.sleep(500L);

    assertThat(hunter.bloodrush(player)).isZero();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("hunter");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), hunter)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private EntityDamageEvent hurt() {
    return new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D, base -> base);
  }
}
