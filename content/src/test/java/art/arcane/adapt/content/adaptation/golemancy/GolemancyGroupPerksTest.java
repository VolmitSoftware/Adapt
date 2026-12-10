package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.golem.GolemGroupPerks;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeArea;
import art.arcane.adapt.content.golem.node.NodeCuboid;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GolemancyGroupPerksTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer runtime;
  private PlayerProfile profile;
  private Skill<?> skill;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Golemancer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillGolemancy.class));
    runtime = adapt.join(player);
    profile = AdaptApi.players().require(player);
    profile.skill(SkillGolemancy.ID).setLevel(100);
    skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("golemancy");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aGroupPerkHoldsOnlyForABoughtMasteryWithALearnedMember() {
    set(GolemAnimusBinding.ID, 1);

    assertThat(GolemGroupPerks.active(player.uuid(), GolemGroupPerks.BINDING)).isFalse();

    masterwork();
    assertThat(GolemGroupPerks.active(player.uuid(), GolemGroupPerks.BINDING)).isFalse();
    buy(GolemGroupPerks.BINDING);
    buy(GolemGroupPerks.GATHERING);

    assertThat(GolemGroupPerks.active(player.uuid(), GolemGroupPerks.BINDING)).isTrue();
    assertThat(GolemGroupPerks.active(player.uuid(), GolemGroupPerks.GATHERING)).isFalse();
    assertThat(GolemGroupPerks.active(UUID.randomUUID(), GolemGroupPerks.BINDING)).isFalse();
  }

  @Test
  void groupPerkTextsNameTheConfiguredNumbers() {
    SkillHost host = SkillHost.of(skill);

    assertThat(host.masteryPerk(Masteries.group(skill, GolemGroupPerks.BINDING))).contains("Linked Nodes").contains("3").contains("96");
    assertThat(host.masteryPerk(Masteries.group(skill, GolemGroupPerks.GATHERING))).contains("Wide Fields").contains("50%");
    assertThat(host.masterworkPerk()).contains("Artificer's Presence").contains("24").contains("25%");
  }

  @Test
  void everyGroupPageLineCarriesItsPerkWithTheNumbersFilledIn() {
    for (Mastery group : skill.getMasteries()) {
      assertThat(Masteries.perk(skill, group)).as(group.id().toString()).contains(": ").doesNotContain("{");
    }
    assertThat(Masteries.perk(skill, Masteries.group(skill, GolemGroupPerks.COMMAND))).contains("Field Repair");
  }

  @Test
  void wideFieldsWidensGatheringNodesOfAnOwnerWithThePerkOnly() {
    NodeCuboid stored = NodeCuboid.symmetric(2, 1, 2);
    NodeRecord harvest = NodeRecord.builder(player.uuid(), NodeType.HARVEST, BlockFace.UP).area(stored).build();
    NodeRecord deposit = NodeRecord.builder(player.uuid(), NodeType.DEPOSIT, BlockFace.UP).area(stored).build();
    set(GolemHarvesterCore.ID, 1);

    assertThat(NodeArea.area(harvest)).isEqualTo(stored);

    masterwork();
    buy(GolemGroupPerks.GATHERING);

    assertThat(NodeArea.area(harvest)).isEqualTo(new NodeCuboid(-3, -2, -3, 3, 2, 3));
    assertThat(NodeArea.volume(harvest)).isEqualTo(7 * 5 * 7);
    assertThat(NodeArea.area(deposit)).isEqualTo(stored);
  }

  @Test
  void aGroupPerkEndsWhenItsLastMemberIsUnlearnedOrTheMasterworkIsUndone() {
    set(GolemAnimusBinding.ID, 1);
    set(GolemNodeWeaving.ID, 1);
    masterwork();
    buy(GolemGroupPerks.BINDING);

    set(GolemAnimusBinding.ID, 0);
    assertThat(GolemGroupPerks.active(player.uuid(), GolemGroupPerks.BINDING)).isTrue();
    set(GolemNodeWeaving.ID, 0);
    assertThat(GolemGroupPerks.active(player.uuid(), GolemGroupPerks.BINDING)).isFalse();

    set(GolemNodeWeaving.ID, 1);
    assertThat(GolemGroupPerks.active(player.uuid(), GolemGroupPerks.BINDING)).isTrue();
    assertThat(SkillMasterworks.unmasterwork(runtime.getData(), SkillGolemancy.ID)).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    assertThat(GolemGroupPerks.active(player.uuid(), GolemGroupPerks.BINDING)).isFalse();
  }

  @Test
  void wideFieldsWidensHarvestLumberBreakerPastureAndFishingNodesOnly() {
    NodeCuboid stored = NodeCuboid.symmetric(2, 1, 2);
    NodeCuboid wide = new NodeCuboid(-3, -2, -3, 3, 2, 3);
    set(GolemHarvesterCore.ID, 1);
    masterwork();
    buy(GolemGroupPerks.GATHERING);

    for (NodeType type : NodeType.values()) {
      NodeRecord node = NodeRecord.builder(player.uuid(), type, BlockFace.UP).area(stored).build();
      boolean gathering = EnumSet.of(NodeType.HARVEST, NodeType.LUMBER, NodeType.BREAKER, NodeType.PASTURE, NodeType.FISHING).contains(type);
      assertThat(NodeArea.area(node)).as(type.name()).isEqualTo(gathering ? wide : stored);
    }
  }

  @Test
  void widenedFacesMoveOutFromTheNodeByTheScale() {
    assertThat(NodeArea.widened(new NodeCuboid(-8, 0, -1, 7, 4, 1), 1.5D)).isEqualTo(new NodeCuboid(-12, 0, -2, 11, 6, 2));
    assertThat(NodeArea.widened(new NodeCuboid(-8, 0, -1, 7, 4, 1), 1D)).isEqualTo(new NodeCuboid(-8, 0, -1, 7, 4, 1));
  }

  private void masterwork() {
    assertThat(profile.masterwork(SkillGolemancy.ID).succeeded()).isTrue();
  }

  private void buy(Id mastery) {
    line().giveKnowledge(20L);
    assertThat(Masteries.buy(runtime.getData(), skill, Masteries.group(skill, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void set(Id id, int level) {
    line().setAdaptation(adaptation(id), level);
  }

  private PlayerSkillLine line() {
    return runtime.getData().getSkillLine("golemancy");
  }

  private Adaptation<?> adaptation(Id id) {
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation.getId().equals(id)) {
        return adaptation;
      }
    }
    throw new AssertionError("No adaptation " + id);
  }
}
