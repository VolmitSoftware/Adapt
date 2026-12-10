package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The wind plates layer has no lifetime of its own, so every way out of Armor-Up must take it down. */
class ArmorUpPlatesLayerTest {
  @TempDir
  Path data;

  private final Set<Id> shown = new HashSet<>();
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private AgilityArmorUp armorUp;

  @BeforeEach
  void start() {
    AdaptPorts.install(LayerPort.class, new LayerPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public boolean show(EntityRef entity, LayerSpec spec) {
        shown.add(spec.layer());
        return true;
      }

      @Override
      public void hide(EntityRef entity, Id layer) {
        shown.remove(layer);
      }
    });
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Runner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    profile = adapt.join(player);
    armorUp = adapt.core().getAdaptServer().getSkillRegistry().getSkill("agility").getAdaptations().stream()
        .filter(AgilityArmorUp.class::isInstance).map(AgilityArmorUp.class::cast).findFirst().orElseThrow();
    armorUp.getConfig().windupTicksSlowest = 1D;
    armorUp.getConfig().windupTicksFastest = 1D;
    profile.getData().getSkillLine("agility").setAdaptation(armorUp, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    AdaptPorts.uninstall(LayerPort.class);
  }

  @Test
  void dyingTakesThePlatesDown() {
    plateUp();

    adapt.post(new PlayerDeathEvent(player, null, null, null, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0,
        false, false, 0, 0, 0));

    assertThat(shown).doesNotContain(AgilityMotionIds.LAYER_WIND_PLATES);
  }

  @Test
  void turningArmorUpOffTakesThePlatesDown() {
    plateUp();

    armorUp.onPlayerPreferencesChanged(PlayerApi.profile(profile));

    assertThat(shown).doesNotContain(AgilityMotionIds.LAYER_WIND_PLATES);
  }

  @Test
  void aSprintingCamelRiderBuildsNoPlates() {
    FakeLiving camel = new FakeLiving(Id.minecraft("camel"), player.location());
    ((FakeWorld) player.world()).add(camel);
    camel.addPassenger(player);
    player.setSprinting(true);

    adapt.post(new PlayerToggleSprintEvent(player, true));
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0.6D, 0D, 0D)));

    assertThat(shown).doesNotContain(AgilityMotionIds.LAYER_WIND_PLATES);
  }

  private void plateUp() {
    player.setSprinting(true);
    adapt.post(new PlayerToggleSprintEvent(player, true));
    assertThat(shown).contains(AgilityMotionIds.LAYER_WIND_PLATES);
  }
}
