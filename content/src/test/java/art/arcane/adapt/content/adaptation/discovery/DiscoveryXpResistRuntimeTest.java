package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.api.event.AdaptEffectEvent;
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

class DiscoveryXpResistRuntimeTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Scholar", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aPlayerShortOfLevelsIsToldHowManyTheSaveNeeds() {
    DiscoveryXpResist.Config config = learn().getConfig();
    config.levelCostAdd = 5;
    config.amplifier = 1D;
    config.levelDrain = 0;
    player.setLevel(2);
    player.setHealth(6D);

    EntityDamageEvent hit = adapt.post(new EntityDamageEvent(player, DamageCause.CUSTOM, Id.minecraft("generic"), 4D,
        FinalDamage.IDENTITY));

    assertThat(hit.damage()).isEqualTo(4D);
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar)
        .contains(Text.key("adapt.discovery.resist.needs").withMarkup("levels", "5").resolve()));
  }

  @Test
  void theShieldRisesTowardTheAttackerAndNotWhereTheBlowThrowsThePlayer() {
    DiscoveryXpResist.Config config = learn().getConfig();
    config.levelCostAdd = 1;
    config.levelDrain = 0;
    player.setLevel(30);
    player.setHealth(6D);
    player.setVelocity(new Vec3(0D, 0.4D, -0.4D));
    FakeLiving attacker = new FakeLiving(Id.minecraft("zombie"), new Loc(player.world(), 3.5D, 61D, 0.5D));
    List<AdaptEffectEvent> shields = new ArrayList<>();
    adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (DiscoveryDeclarations.CUE_XP_SHIELD.equals(event.cue())) {
        shields.add(event);
      }
    });

    adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D,
        false, FinalDamage.IDENTITY));

    assertThat(shields).isNotEmpty();
    Vec3 direction = shields.get(0).args().vector("direction", Vec3.ZERO);
    assertThat(direction.x()).isPositive();
    assertThat(direction.z()).isZero();
  }

  @Test
  void whereTheShieldCueIsNotAttachedAClientWithTheModSeesThePing() {
    DiscoveryXpResist.Config config = learn().getConfig();
    config.levelCostAdd = 1;
    config.levelDrain = 0;
    player.setLevel(30);
    player.setHealth(6D);
    CueClients clients = CueClients.install(adapt, player);
    clients.plain(2.5D, 61D, 2.5D);

    adapt.post(new EntityDamageEvent(player, DamageCause.CUSTOM, Id.minecraft("generic"), 4D, FinalDamage.IDENTITY));
    adapt.core().getFxDirector().onTick();

    assertThat(clients.cues(player)).containsOnlyOnce(TradeLooks.PING);
  }

  private DiscoveryXpResist learn() {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("discovery");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof DiscoveryXpResist resist) {
        profile.getData().getSkillLine("discovery").setAdaptation(adaptation, 1);
        return resist;
      }
    }
    throw new AssertionError("No Experimental Resistance");
  }
}
