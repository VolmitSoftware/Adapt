package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.CueClients;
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

/** Tidal Ward's and Hydro Jet's hooks: cap bonuses, drain holds, pause reads and exemptions, and the jet pool. */
class SeaborneTidalWardHooksTest {
  private static final Id SOURCE = Id.adapt("test/ward_hooks");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Diver", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    SeaborneWet.forgetAll();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aCapBonusRaisesTheCapUntilItsSourceSetsZero() {
    SeaborneTidalWard ward = learn(SeaborneTidalWard.class, 1);
    player.setInWater(true);

    ward.capBonus(player.uuid(), SOURCE, 3D);
    assertThat(ward.getCap(player.uuid(), 1)).isCloseTo(ward.getCap(1) + 3D, within(1.0E-9D));
    for (int i = 0; i < 40; i++) {
      ward.refresh(player, System.currentTimeMillis(), 1D);
    }
    assertThat(player.absorption()).isCloseTo(ward.getCap(1) + 3D, within(1.0E-9D));

    ward.capBonus(player.uuid(), SOURCE, 0D);
    assertThat(ward.getCap(player.uuid(), 1)).isCloseTo(ward.getCap(1), within(1.0E-9D));
  }

  @Test
  void aDrainHoldKeepsTheWardOnDryLand() {
    SeaborneTidalWard ward = learn(SeaborneTidalWard.class, 1);
    ward.getConfig().lingerMillisAtLevelOne = 0D;
    player.setInWater(true);
    ward.refresh(player, System.currentTimeMillis(), 1D);
    double built = player.absorption();
    assertThat(built).isPositive();

    player.setInWater(false);
    ward.holdDrain(player.uuid(), System.currentTimeMillis() + 60_000L);
    ward.refresh(player, System.currentTimeMillis(), 1D);

    assertThat(player.absorption()).isCloseTo(built, within(1.0E-9D));
  }

  @Test
  void aHitPausesTheWardAndAnExemptionKeepsItBuildingAtItsShare() {
    SeaborneTidalWard ward = learn(SeaborneTidalWard.class, 1);
    player.setInWater(true);
    ward.refresh(player, System.currentTimeMillis(), 1D);
    assertThat(ward.paused(player)).isFalse();

    adapt.post(new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("generic"), 1D, FinalDamage.IDENTITY));
    assertThat(ward.paused(player)).isTrue();
    double held = player.absorption();
    ward.refresh(player, System.currentTimeMillis(), 1D);
    assertThat(player.absorption()).isCloseTo(held, within(1.0E-9D));

    ward.pauseExempt(player, System.currentTimeMillis() + 60_000L, 0.5D);
    ward.refresh(player, System.currentTimeMillis(), 1D);
    assertThat(player.absorption()).isCloseTo(held + ward.getGainPerSecond(1) * 0.5D, within(1.0E-9D));
  }

  @Test
  void theJetPoolSpendsOneChargeAtATime() {
    SeaborneHydroJet jet = learn(SeaborneHydroJet.class, 1);
    int ready = jet.charges(player);
    assertThat(ready).isPositive();

    assertThat(jet.spendCharge(player)).isTrue();
    assertThat(jet.charges(player)).isEqualTo(ready - 1);
    for (int i = 1; i < ready; i++) {
      jet.spendCharge(player);
    }
    assertThat(jet.spendCharge(player)).isFalse();
  }

  @Test
  void whereNoLayerIsWornAClientWithTheModSeesTheWardGoUpAsAShell() {
    SeaborneTidalWard ward = learn(SeaborneTidalWard.class, 1);
    player.setInWater(true);
    CueClients clients = CueClients.install(adapt, player);

    ward.refresh(player, System.currentTimeMillis(), 1D);

    assertThat(clients.cues(player)).containsOnlyOnce(SeaborneDeclarations.Cues.WARD_RAISE, Looks.SHELL);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = registry.getSkill("seaborne").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("seaborne").setAdaptation(adaptation, level);
    return adaptation;
  }
}
