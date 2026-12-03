package art.arcane.adapt.engine.mutation.kit;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.player.MutationResult;
import art.arcane.adapt.client.view.MutationCandidate;
import art.arcane.adapt.client.view.MutationSpreadViews;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.mutation.MutationOffers;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Only skills with a kit mutate, only with the partners their kits accept, and never in a pair the server denies; the
 * partner pickers still list the refused skills with the reason.
 */
class MutationOptInTest {
  private static final Rgb WEAVING_COLOR = Rgb.of(0x3366AA);

  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Picky", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class, SkillAxes.class, Weaving.class, Tanning.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    AdaptDebugMode.setActive(player.uuid(), false);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aSkillWithoutAKitIsNeverAParent() {
    levelAll(20);
    Skill<?> weaving = registry.getSkill(Weaving.ID);

    assertThat(check("swords", Weaving.ID.toString(), defaults())).isEqualTo(SkillMutations.Result.INCOMPATIBLE);
    assertThat(check(Weaving.ID.toString(), "swords", defaults())).isEqualTo(SkillMutations.Result.INCOMPATIBLE);
    assertThat(SkillHost.of(weaving).getFuel()).isNull();
    assertThat(registry.getMutatedSkill(new SkillPair(Weaving.ID, SkillSwords.ID))).isNull();
    assertThat(Kits.tint(weaving)).isEqualTo(WEAVING_COLOR);
    assertThat(EnginePlayerProfile.status(SkillMutations.Result.INCOMPATIBLE)).isEqualTo(MutationResult.Status.INCOMPATIBLE);
  }

  @Test
  void aKitThatNamesItsPartnersMergesWithThoseOnly() {
    levelAll(20);

    assertThat(check(Tanning.ID.toString(), "swords", defaults())).isEqualTo(SkillMutations.Result.MUTATED);
    assertThat(check("swords", Tanning.ID.toString(), defaults())).isEqualTo(SkillMutations.Result.MUTATED);
    assertThat(check(Tanning.ID.toString(), "axes", defaults())).isEqualTo(SkillMutations.Result.INCOMPATIBLE);
    assertThat(check("axes", Tanning.ID.toString(), defaults())).isEqualTo(SkillMutations.Result.INCOMPATIBLE);
    assertThat(check("axes", "swords", defaults())).isEqualTo(SkillMutations.Result.MUTATED);
  }

  @Test
  void theDenyListRefusesASkillOrAPairInEitherOrder() throws Exception {
    levelAll(20);
    AdaptConfig.Mutations skill = TomlCodec.fromToml("deniedMutations = [\"axes\"]", AdaptConfig.Mutations.class);
    AdaptConfig.Mutations pair = TomlCodec.fromToml("deniedMutations = [\"kitopt:tanning+swords\"]",
        AdaptConfig.Mutations.class);

    assertThat(defaults().getDeniedMutations()).isEmpty();
    assertThat(check("swords", "axes", skill)).isEqualTo(SkillMutations.Result.DENIED);
    assertThat(check("axes", "swords", skill)).isEqualTo(SkillMutations.Result.DENIED);
    assertThat(check("swords", Tanning.ID.toString(), skill)).isEqualTo(SkillMutations.Result.MUTATED);
    assertThat(check("swords", Tanning.ID.toString(), pair)).isEqualTo(SkillMutations.Result.DENIED);
    assertThat(check(Tanning.ID.toString(), "swords", pair)).isEqualTo(SkillMutations.Result.DENIED);
    assertThat(check("swords", "axes", pair)).isEqualTo(SkillMutations.Result.MUTATED);
    assertThat(EnginePlayerProfile.status(SkillMutations.Result.DENIED)).isEqualTo(MutationResult.Status.DENIED);
  }

  @Test
  void debugModeLiftsTheLevelRuleButNotTheKitOrDenyRules() throws Exception {
    AdaptConfig.Mutations denied = TomlCodec.fromToml("deniedMutations = [\"swords+axes\"]", AdaptConfig.Mutations.class);
    assertThat(check("swords", Tanning.ID.toString(), defaults())).isEqualTo(SkillMutations.Result.LEVEL_TOO_LOW);

    AdaptDebugMode.setActive(player.uuid(), true);

    assertThat(check("swords", Tanning.ID.toString(), defaults())).isEqualTo(SkillMutations.Result.MUTATED);
    assertThat(check("swords", Weaving.ID.toString(), defaults())).isEqualTo(SkillMutations.Result.INCOMPATIBLE);
    assertThat(check("axes", Tanning.ID.toString(), defaults())).isEqualTo(SkillMutations.Result.INCOMPATIBLE);
    assertThat(check("swords", "axes", denied)).isEqualTo(SkillMutations.Result.DENIED);
  }

  @Test
  void refusedPartnersAreListedWithTheirReasonAndMutateIsNotOfferedWithoutAnEligibleOne() throws Exception {
    levelAll(20);
    AdaptConfig.Mutations denied = TomlCodec.fromToml("deniedMutations = [\"swords+axes\"]", AdaptConfig.Mutations.class);
    PlayerData playerData = profile.getData();

    List<MutationCandidate> candidates = MutationSpreadViews.candidates(registry, playerData, registry.getSkill("axes"), denied);

    assertThat(candidates).extracting(MutationCandidate::skillId)
        .containsExactlyInAnyOrder("adapt:swords", Weaving.ID.toString(), Tanning.ID.toString());
    assertThat(candidate(candidates, "adapt:swords").state()).isEqualTo(MutationCandidate.State.DENIED);
    assertThat(candidate(candidates, "adapt:swords").reason()).isEqualTo("Disabled on this server");
    assertThat(candidate(candidates, Weaving.ID.toString()).state()).isEqualTo(MutationCandidate.State.INCOMPATIBLE);
    assertThat(candidate(candidates, Weaving.ID.toString()).reason()).isEqualTo("Incompatible");
    assertThat(candidate(candidates, Tanning.ID.toString()).eligible()).isFalse();
    assertThat(MutationOffers.offered(playerData, registry.getSkill("axes"), registry.getSkills(), denied)).isFalse();
    assertThat(MutationOffers.offered(playerData, registry.getSkill("axes"), registry.getSkills(), defaults())).isTrue();
    assertThat(MutationOffers.leads(playerData, registry.getSkills(), denied)).extracting(Skill::getId)
        .containsExactlyInAnyOrder(SkillSwords.ID, Tanning.ID);
  }

  private static MutationCandidate candidate(List<MutationCandidate> candidates, String skillId) {
    return candidates.stream().filter((MutationCandidate candidate) -> candidate.skillId().equals(skillId)).findFirst()
        .orElseThrow();
  }

  private SkillMutations.Result check(String lead, String partner, AdaptConfig.Mutations config) {
    return SkillMutations.check(profile.getData(), registry.getSkill(lead), registry.getSkill(partner), config);
  }

  private static AdaptConfig.Mutations defaults() {
    return AdaptConfig.get().getMutations();
  }

  private void levelAll(int level) {
    for (Skill<?> skill : registry.getSkills()) {
      PlayerSkillLine line = profile.getData().getSkillLine(SkillHost.lineKey(skill));
      line.setXp(XP.getXpForLevel(level) + 1D);
      line.settleWithoutRewards();
    }
  }

  abstract static class PlainSkill extends SimpleSkill<PlainSkill.Config> {
    PlainSkill(Id id) {
      super(id);
      registerConfiguration(Config.class);
      setIcon(Id.minecraft("string"));
      registerAdaptation(Knack.id(id), () -> new Knack(id));
    }

    @Override
    public boolean isEnabled() {
      return true;
    }

    public static final class Config extends SkillConfig {
    }
  }

  public static final class Weaving extends PlainSkill {
    public static final Id ID = Id.of("kitopt", "weaving");

    public Weaving() {
      super(ID);
      setColor(WEAVING_COLOR);
    }
  }

  public static final class Tanning extends PlainSkill {
    public static final Id ID = Id.of("kitopt", "tanning");

    public Tanning() {
      super(ID);
      registerMutationKit(MutationKit.builder()
          .fuel(TanningFuel::new)
          .sounds(SoundPalette.of(Id.minecraft("entity.player.attack.nodamage"), Id.minecraft("block.tuff.hit"),
              Id.minecraft("entity.chicken.egg"), Id.minecraft("block.wooden_button.click_on")))
          .partners(SkillSwords.ID)
          .build());
    }
  }

  static final class Knack extends SimpleAdaptation<AdaptationConfig> {
    Knack(Id skill) {
      super(id(skill));
      registerConfiguration(AdaptationConfig.class);
      setLocalizationKey("pickaxe.chisel");
    }

    static Id id(Id skill) {
      return Id.of(skill.namespace(), skill.path() + "/knack");
    }

    @Override
    public void addStats(int level, StatLines lines) {
    }
  }

  static final class TanningFuel extends FuelBlock<FuelBlock.Config> {
    TanningFuel() {
      super(Tanning.ID);
      registerConfiguration(FuelBlock.Config.class);
    }

    @Override
    public boolean canPay(FuelUse use) {
      return true;
    }

    @Override
    public boolean pay(FuelUse use) {
      return true;
    }
  }
}
