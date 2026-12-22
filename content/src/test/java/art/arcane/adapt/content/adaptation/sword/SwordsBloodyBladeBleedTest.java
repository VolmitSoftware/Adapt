package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Bloody Blade shows its blood on every bleed beat where the bleed effect is registered game content. */
class SwordsBloodyBladeBleedTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private final List<AdaptEffectEvent> beats = new ArrayList<>();

  @BeforeEach
  void start() {
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public boolean registered() {
        return true;
      }
    });
    platform = TestPlatform.builder(data).build();
    player = platform.player("Duelist", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    profile = adapt.join(player);
    adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (SwordsDeclarations.CUE_BLEED_PULSE.equals(event.cue())) {
        beats.add(event);
      }
    });
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(DeclaredContent.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aRegisteredBleedStillShowsItsBloodOnEveryBeat() {
    learn(3);
    FakeLiving target = zombie();

    adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 4D,
        false, FinalDamage.IDENTITY));
    platform.scheduler().advance(16);

    assertThat(target.hasEffect(AdaptIds.Effects.BLEED)).isTrue();
    assertThat(beats).hasSizeGreaterThanOrEqualTo(2);
    assertThat(beats).allSatisfy((AdaptEffectEvent beat) -> assertThat(beat.location().x()).isEqualTo(target.location().x()));
  }

  private void learn(int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("swords");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof SwordsBloodyBlade) {
        profile.getData().getSkillLine("swords").setAdaptation(adaptation, level);
        return;
      }
    }
    throw new AssertionError("No Bloody Blade");
  }

  private FakeLiving zombie() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.trait(EntityTrait.ZOMBIE);
    return zombie;
  }
}
