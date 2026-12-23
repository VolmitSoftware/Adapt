package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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

class UnarmedComboChainTest {
  private static final Id PLAYER_ATTACK = Id.minecraft("player_attack");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Brawler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void infiniteComboIsEarnedWithin25UnbrokenHitsAtMaxLevel() {
    learnMax(UnarmedComboChain.class);
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 1.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);

    for (int hit = 0; hit < 25; hit++) {
      adapt.post(new EntityDamageByEntityEvent(zombie, player, player, DamageCause.ENTITY_ATTACK, PLAYER_ATTACK, 1D, false, null));
    }

    assertThat(profile.getData().isGranted("challenge_unarmed_combo_10")).isTrue();
    assertThat(profile.getData().isGranted("challenge_unarmed_combo_25")).isTrue();
  }

  @Test
  void theComboMarkFacesTheAttackerOnTheLevel() {
    Vec3 toward = UnarmedComboChain.meterArgs(1, 10, new Vec3(0D, 1.4D, 2D)).vector("direction", Vec3.ZERO);
    assertThat(toward).isEqualTo(new Vec3(0D, 0D, 2D));
  }

  private void learnMax(Class<? extends Adaptation<?>> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("unarmed");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("unarmed").setAdaptation(adaptation, adaptation.getMaxLevel());
        return;
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
