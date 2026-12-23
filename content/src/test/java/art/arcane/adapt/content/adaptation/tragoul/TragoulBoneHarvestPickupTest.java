package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeItemEntity;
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

class TragoulBoneHarvestPickupTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private TragoulBoneHarvest harvest;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Reaper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    profile = adapt.join(player);
    for (Adaptation<?> adaptation : adapt.core().getAdaptServer().getSkillRegistry().getSkill("tragoul").getAdaptations()) {
      if (adaptation instanceof TragoulBoneHarvest found) {
        harvest = found;
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aGlobeNoLongerTrackedIsNeverPickedUpAsARealItem() {
    FakeItemEntity stale = platform.world().add(new FakeItemEntity(at(), TragoulBoneHarvest.globe(true)));
    stale.data().set(TragoulBoneHarvest.GLOBE_KEY, (byte) 1);

    EntityPickupItemEvent pickup = adapt.post(new EntityPickupItemEvent(player, stale, 0));

    assertThat(pickup.isCancelled()).isTrue();
  }

  @Test
  void aPlayerWithoutBoneHarvestCannotTakeATrackedGlobe() {
    harvest.dropGlobe(player, at(), false, 1);
    FakeItemEntity globe = platform.world().items().getFirst();

    EntityPickupItemEvent pickup = adapt.post(new EntityPickupItemEvent(player, globe, 0));

    assertThat(pickup.isCancelled()).isTrue();
    assertThat(globe.isPersistent()).isFalse();
  }

  @Test
  void aBoneGlobeGrantsOneBuffAtLevelOne() {
    assertThat(buffsFromBoneGlobe()).isEqualTo(1);
  }

  @Test
  void aBoneGlobeGrantsTheMasterworkLevelsBuffCount() {
    profile.getData().addMasterwork(SkillTragOul.ID);

    assertThat(buffsFromBoneGlobe()).isEqualTo(2);
  }

  @Test
  void aClientWithTheModSeesTheBloodDrawnIn() {
    CueClients clients = CueClients.install(adapt, player);

    harvest.applyBuff(player, true, 1);

    assertThat(clients.cues(player)).containsOnlyOnce(Looks.GATHER);
    assertThat(clients.shown(player)).isEmpty();
  }

  private int buffsFromBoneGlobe() {
    profile.getData().getSkillLine("tragoul").setAdaptation(harvest, 1);
    harvest.dropGlobe(player, at(), false, 1);
    FakeItemEntity globe = platform.world().items().getFirst();

    EntityPickupItemEvent pickup = adapt.post(new EntityPickupItemEvent(player, globe, 0));

    assertThat(pickup.isCancelled()).isTrue();
    return player.effects().size() + (player.modifiers(Attributes.MOVEMENT_SPEED).isEmpty() ? 0 : 1)
        + (player.modifiers(Attributes.JUMP_STRENGTH).isEmpty() ? 0 : 1);
  }

  private Loc at() {
    return new Loc(platform.world(), 1.5D, 61D, 0.5D);
  }
}
