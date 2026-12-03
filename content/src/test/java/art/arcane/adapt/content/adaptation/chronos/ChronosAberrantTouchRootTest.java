package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

class ChronosAberrantTouchRootTest {
  private static final Id PLAYER_ATTACK = Id.minecraft("player_attack");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private ChronosAberrantTouch touch;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    AdaptPlayer profile = adapt.join(player);
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof ChronosAberrantTouch found) {
        profile.getData().getSkillLine("chronos").setAdaptation(found, found.getMaxLevel());
        touch = found;
      }
    }
    touch.getConfig().cooldownMillis = 0L;
    touch.getConfig().hungerCost = 0D;
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theFifthHitOnAPlayerSlowsLessThanARoot() {
    FakePlayer rival = platform.player("Rival", 1.5D, 61D, 0.5D);
    adapt.join(rival);

    EffectInstance slow = fiveHits(rival);

    assertThat(slow.amplifier()).isEqualTo(touch.getConfig().playerRootAmplifier);
    assertThat(slow.durationTicks()).isEqualTo(touch.getConfig().playerRootDurationTicks);
    assertThat(touch.getConfig().playerRootAmplifier).isLessThan(touch.getConfig().rootAmplifier);
  }

  @Test
  void theFifthHitOnAMobStillRoots() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 1.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);

    EffectInstance slow = fiveHits(zombie);

    assertThat(slow.amplifier()).isEqualTo(touch.getConfig().rootAmplifier);
  }

  private EffectInstance fiveHits(LivingRef target) {
    for (int i = 0; i < touch.getConfig().rootAtStacks; i++) {
      adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK, PLAYER_ATTACK, 1D, false, null));
    }
    EffectInstance slow = target.effect(SLOWNESS);
    assertThat(slow).isNotNull();
    return slow;
  }
}
