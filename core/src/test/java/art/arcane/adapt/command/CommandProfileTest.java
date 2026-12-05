package art.arcane.adapt.command;

import art.arcane.adapt.api.player.OrphanedLine;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptationLearnEvent;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.player.LearnOptions;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.item.ExperienceOrb;
import art.arcane.adapt.engine.mutation.MutationOrigin;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerAdaptation;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import art.arcane.adapt.util.director.context.AdaptationListingHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The progress commands, run from the console against a real core, change the player through their profile. */
class CommandProfileTest {
  private static final Id SWORDS = Id.adapt("swords");
  private static final Id STEALTH = Id.adapt("stealth");

  @TempDir
  Path data;

  private final Console console = new Console();
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer runtime;
  private EnginePlayerProfile profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Target", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class, SkillStealth.class));
    runtime = adapt.join(player);
    runtime.getData().setMasterXp(XP.getXpForLevel(40));
    profile = PlayerApi.directory().require(player);
    CommandContext.touch(console);
  }

  @AfterEach
  void stop() {
    CommandContext.remove();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void setSkillSetsTheLevel() {
    new CommandSet().skill(new AdaptationListingHandler.SkillOrAll("swords"), 9, player);

    assertThat(profile.skill(SWORDS).level()).isEqualTo(9);
    assertThat(console.last()).contains("9");
  }

  @Test
  void skillArgumentsResolveAsIdsAndUnknownOnesStopTheCommand() {
    new CommandSet().skill(new AdaptationListingHandler.SkillOrAll("swords:swords"), 5, player);
    assertThat(console.last()).contains("Unknown skill: swords:swords.");
    new CommandSet().skill(new AdaptationListingHandler.SkillOrAll("adapt:nothing"), 5, player);
    assertThat(console.last()).contains("Unknown skill: adapt:nothing.");
    assertThat(profile.skill(SWORDS).level()).isZero();

    new CommandSet().skill(new AdaptationListingHandler.SkillOrAll("swords"), 5, player);
    assertThat(profile.skill(SWORDS).level()).isEqualTo(5);
    new CommandSet().skill(new AdaptationListingHandler.SkillOrAll("adapt:swords"), 6, player);
    assertThat(profile.skill(SWORDS).level()).isEqualTo(6);
  }

  @Test
  void setSkillAllSetsEveryAvailableLineAndNamesTheOneItCouldNot() {
    suspendSwords();

    new CommandSet().skill(new AdaptationListingHandler.SkillOrAll("all"), 7, player);

    assertThat(profile.skill(STEALTH).level()).isEqualTo(7);
    assertThat(console.all()).anySatisfy(line -> assertThat(line).contains("Set 1 skill lines of Target to level 7."))
        .anySatisfy(line -> assertThat(line).contains("Failed for adapt:swords+gone:shadow (unavailable)."));
  }

  @Test
  void setSkillRefusesALevelOutOfRange() {
    new CommandSet().skill(new AdaptationListingHandler.SkillOrAll("swords"), 101, player);

    assertThat(console.last()).contains("between 0 and 100");
    assertThat(profile.skill(SWORDS).level()).isZero();
  }

  @Test
  void addXpAllAwardsEveryAvailableLineAndNamesTheOneItCouldNot() {
    suspendSwords();

    new CommandAdd().xp(new AdaptationListingHandler.SkillOrAll("all"), 500D, player);

    assertThat(profile.skill(STEALTH).xp()).isGreaterThanOrEqualTo(500D);
    assertThat(console.all()).anySatisfy(line -> assertThat(line).contains("to 1 skill lines of Target"))
        .anySatisfy(line -> assertThat(line).contains("Failed for adapt:swords+gone:shadow (unavailable)."));
  }

  @Test
  void addXpToANamedSkillAndRefuseANonPositiveAmount() {
    new CommandAdd().xp(new AdaptationListingHandler.SkillOrAll("swords"), 0D, player);
    assertThat(console.last()).contains("above 0");
    assertThat(profile.skill(SWORDS).xp()).isZero();

    new CommandAdd().xp(new AdaptationListingHandler.SkillOrAll("swords"), 250D, player);
    assertThat(profile.skill(SWORDS).xp()).isGreaterThanOrEqualTo(250D);
    assertThat(profile.skill(STEALTH).xp()).isZero();
    assertThat(console.last()).contains("adapt:swords");
  }

  @Test
  void addKnowledgeAddsAndANegativeAmountRemoves() {
    new CommandAdd().knowledge(new AdaptationListingHandler.SkillOrAll("all"), 12L, player);
    assertThat(profile.skill(SWORDS).knowledge()).isEqualTo(12L);
    assertThat(profile.skill(STEALTH).knowledge()).isEqualTo(12L);

    new CommandAdd().knowledge(new AdaptationListingHandler.SkillOrAll("stealth"), -5L, player);
    assertThat(profile.skill(STEALTH).knowledge()).isEqualTo(7L);

    new CommandAdd().knowledge(new AdaptationListingHandler.SkillOrAll("stealth"), 0L, player);
    assertThat(console.last()).contains("must not be 0");
  }

  @Test
  void anAllOrbLeavesOutADisabledSkillAndNamesIt() {
    adapt.core().getAdaptServer().getSkillRegistry().veto(Set.of(STEALTH));

    new CommandOrb().xp(new AdaptationListingHandler.AdaptationSkillList("all"), 10, player);

    List<ItemRef> orbs = player.inventory().contents().stream()
        .filter(item -> item != null && ExperienceOrb.get(item) != null).toList();
    assertThat(orbs).singleElement().satisfies(orb -> assertThat(ExperienceOrb.get(orb).getExperienceMap())
        .containsOnlyKeys("adapt:swords"));
    assertThat(console.all()).anySatisfy(line -> assertThat(line).contains("Giving an orb for 1 skills."))
        .anySatisfy(line -> assertThat(line).contains("Failed for adapt:stealth (disabled)."));
  }

  @Test
  void adaptationArgumentsResolveAsIdsAndUnknownOnesStopTheCommand() {
    Adaptation<?> adaptation = first();
    String legacy = "swords:" + adaptation.getId().path().replace('/', '-');

    new CommandSet().adaptation(new AdaptationListingHandler.AdaptationProvider(legacy), 1, true, player);
    assertThat(console.last()).contains("Unknown adaptation: " + legacy + ".");
    new CommandSet().adaptation(new AdaptationListingHandler.AdaptationProvider("adapt:sword/nothing"), 1, true, player);
    assertThat(console.last()).contains("Unknown adaptation: adapt:sword/nothing.");
    assertThat(profile.level(adaptation.getId())).isZero();

    new CommandSet().adaptation(new AdaptationListingHandler.AdaptationProvider(adaptation.getId().path()), 1, true, player);
    assertThat(profile.level(adaptation.getId())).isEqualTo(1);
    new CommandSet().adaptation(new AdaptationListingHandler.AdaptationProvider(adaptation.getId().toString()), 2, true, player);
    assertThat(profile.level(adaptation.getId())).isEqualTo(2);
  }

  @Test
  void setAdaptationLearnsThroughTheProfileFiresTheLearnEventAndLevelZeroUnlearns() {
    Adaptation<?> adaptation = first();
    List<AdaptationLearnEvent> learned = new ArrayList<>();
    adapt.bus().register(this, AdaptationLearnEvent.class, EventPriority.MONITOR, false, learned::add);
    AdaptationListingHandler.AdaptationProvider target =
        new AdaptationListingHandler.AdaptationProvider(adaptation.getId().toString());

    new CommandSet().adaptation(target, 2, true, player);

    assertThat(profile.level(adaptation.getId())).isEqualTo(2);
    assertThat(learned).singleElement().satisfies((AdaptationLearnEvent event) -> {
      assertThat(event.forced()).isTrue();
      assertThat(event.cost()).isZero();
    });

    new CommandSet().adaptation(target, 0, true, player);
    assertThat(profile.level(adaptation.getId())).isZero();
  }

  @Test
  void aCancelledLearnIsReported() {
    Adaptation<?> adaptation = first();
    adapt.bus().register(this, AdaptationLearnEvent.class, EventPriority.NORMAL, false,
        (AdaptationLearnEvent event) -> event.setCancelled(true));

    new CommandSet().adaptation(new AdaptationListingHandler.AdaptationProvider(adaptation.getId().toString()), 1, true,
        player);

    assertThat(profile.level(adaptation.getId())).isZero();
    assertThat(console.last()).contains(adaptation.getId().toString());
  }

  @Test
  void setAdaptationChargesUnlessForcedAndSaysWhyItRefuses() {
    Adaptation<?> adaptation = first();
    AdaptationListingHandler.AdaptationProvider target =
        new AdaptationListingHandler.AdaptationProvider(adaptation.getId().toString());

    new CommandSet().adaptation(target, 1, false, player);
    assertThat(profile.level(adaptation.getId())).isZero();
    assertThat(console.last()).contains(String.valueOf(adaptation.getCostFor(1, 0)));

    profile.skill(SWORDS).addKnowledge(adaptation.getCostFor(1, 0));
    new CommandSet().adaptation(target, 1, false, player);
    assertThat(profile.level(adaptation.getId())).isEqualTo(1);
    assertThat(profile.skill(SWORDS).knowledge()).isZero();

    new CommandSet().adaptation(target, 3, true, player);
    assertThat(profile.level(adaptation.getId())).isEqualTo(3);
    new CommandSet().adaptation(target, 0, true, player);
    assertThat(profile.level(adaptation.getId())).isZero();
  }

  @Test
  void unmutateSplitsOneOrEveryMutationThroughTheProfile() {
    profile.skill(SWORDS).setLevel(20);
    profile.skill(STEALTH).setLevel(20);
    profile.mutate(SWORDS, STEALTH);

    new CommandAdapt().unmutate("nothing", player);
    assertThat(profile.mutations()).hasSize(1);
    new CommandAdapt().unmutate("stealth", player);
    assertThat(profile.mutations()).isEmpty();

    profile.mutate(SWORDS, STEALTH);
    new CommandAdapt().unmutate("all", player);
    assertThat(profile.mutations()).isEmpty();
    assertThat(profile.skill(STEALTH).level()).isEqualTo(20);
    assertThat(console.last()).contains("Removed 1 mutations from Target.");
  }

  @Test
  void aPlayerUndoesAMasterworkOnlyInDebugModeAndTheConsoleAlways() {
    profile.skill(SWORDS).setLevel(20);
    assertThat(profile.masterwork(SWORDS).succeeded()).isTrue();
    console.self = player;

    new CommandAdapt().unmasterwork("swords", player);
    assertThat(profile.masterworks()).containsExactly(SWORDS);
    assertThat(console.last()).contains("debug mode");

    AdaptDebugMode.setActive(player.uuid(), true);
    console.denied = true;
    try {
      new CommandAdapt().unmasterwork("swords", player);
    } finally {
      AdaptDebugMode.setActive(player.uuid(), false);
      console.denied = false;
    }
    assertThat(profile.masterworks()).isEmpty();

    assertThat(profile.masterwork(SWORDS).succeeded()).isTrue();
    console.self = null;
    new CommandAdapt().unmasterwork("all", player);
    assertThat(profile.masterworks()).isEmpty();
    profile.skill(STEALTH).setLevel(20);
    assertThat(profile.mutate(SWORDS, STEALTH).succeeded()).isTrue();
  }

  @Test
  void boostAddsAPlayerMultiplierAndAGlobalBoostAServerOne() {
    int before = runtime.getData().getMultipliers().size();
    new CommandAdapt().boost(30L, 2D, player, false);
    assertThat(runtime.getData().getMultipliers()).hasSize(before + 1);

    int global = adapt.core().getAdaptServer().getData().getMultipliers().size();
    new CommandAdapt().boost(30L, 2D, null, true);
    assertThat(adapt.core().getAdaptServer().getData().getMultipliers()).hasSize(global + 1);

    new CommandAdapt().boost(30L, 2D, player, true);
    assertThat(console.last()).contains("player=");
    assertThat(adapt.core().getAdaptServer().getData().getMultipliers()).hasSize(global + 1);
    assertThat(runtime.getData().getMultipliers()).hasSize(before + 1);
  }

  @Test
  void boostTakesItsDurationAndMultiplierAsPositionalArguments() {
    int before = runtime.getData().getMultipliers().size();

    new AdaptCommands().execute(console, "adapt", new String[]{"boost", "30", "2", "player=Target"});

    assertThat(runtime.getData().getMultipliers()).hasSize(before + 1);
    assertThat(console.last()).contains("Boosted XP by").contains("30 seconds");
  }

  @Test
  void anUnknownGuiTargetIsNamed() {
    new CommandAdapt().gui(new AdaptationListingHandler.AdaptationList("nothing"), player, false);

    assertThat(console.last()).contains("Unknown GUI target 'adapt:nothing'. Use main, a skill or an adaptation.");
  }

  @Test
  void clearSubcommandsKeepOrphans() {
    Adaptation<?> adaptation = first();
    profile.skill(SWORDS).setLevel(6);
    profile.skill(SWORDS).addKnowledge(30L);
    profile.learn(adaptation.getId(), 1, LearnOptions.forced().quietly());
    profile.addStat("test.counter", 1D);
    orphan("gone:shadow");

    new CommandClear().knowledge(player);
    assertThat(profile.skill(SWORDS).knowledge()).isZero();
    new CommandClear().adaptations(player);
    assertThat(profile.level(adaptation.getId())).isZero();
    new CommandClear().stats(player);
    assertThat(profile.stat("test.counter")).isZero();
    new CommandClear().xp(player);
    assertThat(profile.skill(SWORDS).level()).isZero();
    new CommandClear().all(player);
    assertThat(profile.orphans()).extracting(orphan -> orphan.line()).containsExactly(new OrphanedLine.Line(Id.of("gone", "shadow")));
  }

  @Test
  void orphansListRefundAndPurgeANamespace() {
    profile.skill(SWORDS).setLevel(4);
    PlayerSkillLine swords = runtime.getData().getSkillLine("swords");
    PlayerAdaptation stored = new PlayerAdaptation();
    stored.setId("gone:swords/edge");
    stored.setLevel(2);
    stored.setKnowledge(9L);
    swords.getAdaptations().put("gone:swords/edge", stored);
    orphan("gone:shadow");
    CommandOrphans orphans = new CommandOrphans();

    orphans.list("gone", player);
    assertThat(console.all()).anySatisfy(line -> assertThat(line).contains("gone:swords/edge"))
        .anySatisfy(line -> assertThat(line).contains("gone:shadow"));
    orphans.list("other", null);
    assertThat(console.last()).contains("other");

    orphans.refund("gone", player);
    assertThat(profile.skill(SWORDS).knowledge()).isEqualTo(9L);
    assertThat(profile.orphans()).hasSize(1);

    orphans.purge("gone", null);
    assertThat(profile.orphans()).isEmpty();
  }

  @Test
  void orphansRefundAndPurgeEveryNamespaceForAStar() {
    PlayerSkillLine swords = runtime.getData().getSkillLine("swords");
    PlayerAdaptation stored = new PlayerAdaptation();
    stored.setId("gone:swords/edge");
    stored.setLevel(2);
    stored.setKnowledge(7L);
    swords.getAdaptations().put("gone:swords/edge", stored);
    orphan("gone:shadow");
    orphan("lost:echo");
    CommandOrphans orphans = new CommandOrphans();

    orphans.refund("*", player);
    assertThat(profile.skill(SWORDS).knowledge()).isEqualTo(7L);
    assertThat(profile.orphans()).extracting(orphan -> orphan.line()).containsExactlyInAnyOrder(
        new OrphanedLine.Line(Id.of("gone", "shadow")), new OrphanedLine.Line(Id.of("lost", "echo")));

    orphans.purge("*", player);
    assertThat(profile.orphans()).isEmpty();
  }

  @Test
  void orphansNeedThePermission() {
    console.denied = true;
    orphan("gone:shadow");

    new AdaptCommands().execute(console, "adapt", new String[]{"orphans", "purge", "gone", "player=Target"});

    assertThat(profile.orphans()).hasSize(1);
    assertThat(console.last()).contains(CommandOrphans.PERMISSION);
  }

  /** Merges swords with a skill no addon provides, so its line stays stored but cannot take changes. */
  private void suspendSwords() {
    SkillPair pair = new SkillPair(SWORDS, Id.of("gone", "shadow"));
    PlayerSkillLine merged = new PlayerSkillLine();
    merged.setLine(pair.key());
    runtime.getData().installMutation(pair, merged, new MutationOrigin(0D, 0D));
    assertThat(profile.skill(SWORDS).isAvailable()).isFalse();
  }

  private void orphan(String key) {
    PlayerSkillLine line = new PlayerSkillLine();
    line.setLine(key);
    line.setXp(50D);
    line.settleWithoutRewards();
    runtime.getData().getSkillLines().put(key, line);
  }

  private Adaptation<?> first() {
    return adapt.core().getAdaptServer().getSkillRegistry().getSkill(SWORDS).getAdaptations().getFirst();
  }

  private static final class Console implements CommandSource {
    private final List<String> messages = new ArrayList<>();
    private boolean denied;
    private PlayerRef self;

    @Override
    public String name() {
      return "Console";
    }

    @Override
    public Optional<PlayerRef> player() {
      return Optional.ofNullable(self);
    }

    @Override
    public boolean hasPermission(String node) {
      return !denied;
    }

    @Override
    public boolean isOp() {
      return true;
    }

    @Override
    public void sendSection(String sectionText) {
      messages.add(C.stripColor(sectionText));
    }

    @Override
    public void sendLiteral(String plainText) {
      messages.add(plainText);
    }

    @Override
    public void sendMarkup(String markup) {
      messages.add(C.stripColor(markup));
    }

    List<String> all() {
      return List.copyOf(messages);
    }

    String last() {
      assertThat(messages).isNotEmpty();
      return messages.getLast();
    }
  }
}
