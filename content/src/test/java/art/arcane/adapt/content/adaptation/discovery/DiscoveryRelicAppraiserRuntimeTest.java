package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class DiscoveryRelicAppraiserRuntimeTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Appraiser", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(DeclaredContent.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aRelicStampedAsARegisteredComponentPaysOnlyOnce() throws InterruptedException {
    AdaptPorts.install(DeclaredContent.class, new ComponentsInItemData());
    DiscoveryRelicAppraiser appraiser = learn();
    FakeItem disc = FakeItem.of("music_disc_cat");
    player.holding(disc);
    player.setSneaking(true);

    click();
    double first = XpPaid.by(profile, appraiser);
    Thread.sleep(450L);
    click();

    assertThat(first).isPositive();
    assertThat(XpPaid.by(profile, appraiser)).isEqualTo(first);
  }

  @Test
  void whereTheAppraisalCueIsNotAttachedAClientWithTheModSeesTheGather() {
    learn();
    player.holding(FakeItem.of("music_disc_cat"));
    player.setSneaking(true);
    CueClients clients = CueClients.install(adapt, player);
    clients.plain(2.5D, 61D, 2.5D);

    click();
    adapt.core().getFxDirector().onTick();

    assertThat(clients.cues(player)).containsOnlyOnce(Looks.GATHER);
  }

  private void click() {
    ItemRef hand = player.inventory().mainHand();
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, hand, null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private DiscoveryRelicAppraiser learn() {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("discovery");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof DiscoveryRelicAppraiser appraiser) {
        profile.getData().getSkillLine("discovery").setAdaptation(adaptation, 1);
        return appraiser;
      }
    }
    throw new AssertionError("No relic appraiser");
  }

  /** Keeps declared components as item data under the component id, as the modded registry does. */
  private static final class ComponentsInItemData implements DeclaredContent {
    @Override
    public boolean registered() {
      return true;
    }

    @Override
    public <D> Optional<D> readComponent(ItemComponent.Definition<D> definition, ItemRef item) {
      return Optional.ofNullable(item.data().get(key(definition)));
    }

    @Override
    public <D> boolean writeComponent(ItemComponent.Definition<D> definition, ItemRef item, D value) {
      item.data().set(key(definition), value);
      return true;
    }

    private static <D> DataKey<D> key(ItemComponent.Definition<D> definition) {
      return DataKey.of(definition.id(), definition.codec());
    }
  }
}
