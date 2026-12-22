package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.RecordingFx;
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

/** Armor-Up straps on one leather band per bracket through an attached cue; it shows no layer and no iron. */
class ArmorUpStrapsTest {
  @TempDir
  Path data;

  private final Set<Id> shown = new HashSet<>();
  private final List<AdaptEffectEvent> straps = new ArrayList<>();
  private TestAdapt adapt;
  private TestPlatform platform;
  private FakePlayer player;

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
    platform = TestPlatform.builder(data).build();
    player = platform.player("Runner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    AdaptPlayer profile = adapt.join(player);
    AgilityArmorUp armorUp = adapt.core().getAdaptServer().getSkillRegistry().getSkill("agility").getAdaptations().stream()
        .filter(AgilityArmorUp.class::isInstance).map(AgilityArmorUp.class::cast).findFirst().orElseThrow();
    armorUp.getConfig().windupTicksSlowest = 1D;
    armorUp.getConfig().windupTicksFastest = 1D;
    profile.getData().getSkillLine("agility").setAdaptation(armorUp, 1);
    adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.ATTACH && AgilityMotionIds.CUE_WIND_STRAPS.equals(event.cue())) {
        straps.add(event);
      }
    });
  }

  @AfterEach
  void stop() {
    adapt.close();
    AdaptPorts.uninstall(LayerPort.class);
  }

  @Test
  void sprintingStrapsOnBandsWithNoLayerAndNoIron() {
    player.setSprinting(true);

    adapt.post(new PlayerToggleSprintEvent(player, true));

    assertThat(straps).isNotEmpty().allSatisfy((AdaptEffectEvent strap) -> {
      assertThat(strap.entity()).isSameAs(player);
      assertThat(strap.args().integer("bracket", 0)).isBetween(1, 4);
    });
    assertThat(shown).doesNotContain(AgilityMotionIds.LAYER_WIND_PLATES);
    assertThat(platform.fx().sounds()).noneMatch((RecordingFx.Sound s) -> s.sound().path().contains("iron")
        || s.sound().path().contains("netherite") || s.sound().path().contains("anvil"));
    assertThat(platform.fx().particles()).noneMatch((RecordingFx.Particle p) -> p.spec().type().path().equals("end_rod")
        || p.spec().type().path().equals("dust"));
  }

  @Test
  void aSprintingCamelRiderBuildsNoStraps() {
    FakeLiving camel = new FakeLiving(Id.minecraft("camel"), player.location());
    ((FakeWorld) player.world()).add(camel);
    camel.addPassenger(player);
    player.setSprinting(true);

    adapt.post(new PlayerToggleSprintEvent(player, true));
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0.6D, 0D, 0D)));

    assertThat(straps).isEmpty();
  }
}
