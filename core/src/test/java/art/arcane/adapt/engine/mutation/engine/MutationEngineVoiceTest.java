package art.arcane.adapt.engine.mutation.engine;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.AdaptAddon;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.player.MutationResult;
import art.arcane.adapt.api.text.MessageBundle;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerAdaptation;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestKits;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One activation voice per use: a landed run plays the pair's sounds and the private hand gesture, a quiet outcome
 * and a quiet-voiced signature land without either, and a quiet quote stays quiet when it is spent.
 */
class MutationEngineVoiceTest {
  private static final Id SWORDS = Id.adapt("swords");
  private static final Id SMITHING = Id.of("forge", "smithing");
  private static final SkillPair PAIR = new SkillPair(SWORDS, SMITHING);
  private static volatile Outcome next = Outcome.INSTANT;

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private int heardBefore;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    AdaptApi.addons().install(new Forge());
    AdaptPlayer runtime = adapt.join(player);
    runtime.getData().setMasterXp(XP.getXpForLevel(40));
    EnginePlayerProfile profile = PlayerApi.directory().require(player);
    profile.skill(SWORDS).setLevel(20);
    profile.skill(SMITHING).setLevel(20);
    assertThat(profile.mutate(SWORDS, SMITHING).status()).isEqualTo(MutationResult.Status.MUTATED);
    PlayerSkillLine merged = runtime.getData().getSkillLine(PAIR.key());
    for (AbilitySlot slot : List.of(AbilitySlot.FIRST, AbilitySlot.SECOND)) {
      PlayerAdaptation ability = new PlayerAdaptation();
      ability.setId(MutationAdaptation.id(PAIR, slot).toString());
      ability.setLevel(1);
      merged.getAdaptations().put(MutationAdaptation.id(PAIR, slot).toString(), ability);
    }
    next = Outcome.INSTANT;
    for (int tick = 0; tick < 40; tick++) {
      adapt.core().getFxDirector().onTick();
    }
    platform.scheduler().advance(40);
    platform.fx().clear();
    heardBefore = player.heardSounds().size();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aLandedRunPlaysThePairVoiceAndThreePrivateMarks() {
    assertThat(engine().signature(signature(AbilitySlot.FIRST), player, null, null, false)).isTrue();
    render();

    assertThat(heard()).isNotEmpty();
    assertThat(privateMarks()).isEqualTo(3);
  }

  @Test
  void aQuietOutcomeLandsWithoutVoiceOrGesture() {
    next = Outcome.QUIET;

    assertThat(engine().signature(signature(AbilitySlot.FIRST), player, null, null, false)).isTrue();
    render();

    assertThat(heard()).isEmpty();
    assertThat(privateMarks()).isZero();
  }

  @Test
  void aQuietVoicedSignatureLandsWithoutVoiceOrGesture() {
    assertThat(engine().signature(signature(AbilitySlot.SECOND), player, null, null, false)).isTrue();
    render();

    assertThat(heard()).isEmpty();
    assertThat(privateMarks()).isZero();
  }

  @Test
  void aQuietQuoteStaysQuietWhenSpent() {
    next = Outcome.QUIET;
    Signature<?> anvil = signature(AbilitySlot.FIRST);

    assertThat(engine().quote(anvil, player, null, null, false)).isTrue();
    assertThat(engine().spendQuote(anvil, player)).isTrue();
    render();

    assertThat(heard()).isEmpty();
    assertThat(privateMarks()).isZero();
  }

  @Test
  void aVoicedQuotePlaysWhenSpent() {
    Signature<?> anvil = signature(AbilitySlot.FIRST);

    assertThat(engine().quote(anvil, player, null, null, false)).isTrue();
    render();
    assertThat(heard()).isEmpty();

    assertThat(engine().spendQuote(anvil, player)).isTrue();
    render();
    assertThat(heard()).isNotEmpty();
    assertThat(privateMarks()).isEqualTo(3);
  }

  @Test
  void onlyAQuietOutcomeIsUnvoiced() {
    assertThat(Outcome.QUIET.landed()).isTrue();
    assertThat(Outcome.QUIET.voiced()).isFalse();
    assertThat(Outcome.INSTANT.voiced()).isTrue();
    assertThat(Outcome.lasting(player, 20).voiced()).isTrue();
    assertThat(Outcome.QUIET).isNotEqualTo(Outcome.INSTANT);
  }

  private List<Id> heard() {
    return player.heardSounds().subList(heardBefore, player.heardSounds().size());
  }

  private long privateMarks() {
    Rgb swords = adapt.core().getAdaptServer().getSkillRegistry().getAnySkill(SWORDS).getColor();
    ParticleSpec gesture = Particles.dustTransition(swords, Rgb.of(0x8A6D3B), 0.48F);
    return platform.fx().particles().stream().filter(p -> player.equals(p.viewer()) && gesture.equals(p.spec())).count();
  }

  private void render() {
    for (int tick = 0; tick <= 6; tick++) {
      adapt.core().getFxDirector().onTick();
    }
    platform.scheduler().advance(4);
  }

  private MutationEngine engine() {
    return adapt.core().getAdaptServer().getSkillRegistry().getMutationEngine();
  }

  private static Signature<?> signature(AbilitySlot slot) {
    return (Signature<?>) AdaptApi.content().mutated(new MutationSlot(PAIR, slot)).orElseThrow();
  }

  static final class Forge implements AdaptAddon {
    @Override
    public String namespace() {
      return "forge";
    }

    @Override
    public void register(ContentRegistrar registrar) {
      registrar.messages(MessageBundle.builder()
          .message("skill.smithing.name", "Smithing")
          .message("skill.smithing.description", "Shape metal.")
          .message("adaptation.smithing.temper.name", "Temper")
          .message("adaptation.smithing.temper.description", "Harden a blade.")
          .message("pair.adapt.swords.forge.smithing.first.name", "Anvil Echo")
          .message("pair.adapt.swords.forge.smithing.first.description", "A hit rings the anvil.")
          .message("pair.adapt.swords.forge.smithing.second.name", "Muffled Anvil")
          .message("pair.adapt.swords.forge.smithing.second.description", "A hit rings nothing.")
          .build());
      registrar.skill(SMITHING, Smithing::new);
      registrar.signature(SWORDS, SMITHING, AbilitySlot.FIRST, Anvil::new);
      registrar.signature(SWORDS, SMITHING, AbilitySlot.SECOND, Muffled::new);
    }
  }

  public static final class Smithing extends SimpleSkill<Smithing.Config> {
    public Smithing() {
      super(SMITHING);
      registerConfiguration(Config.class);
      setColor(Rgb.of(0x8A6D3B));
      setIcon(Id.minecraft("anvil"));
      Id temper = Id.of("forge", "smithing/temper");
      registerAdaptation(temper, () -> new Temper(temper));
      registerMutationKit(TestKits.open(SMITHING));
    }

    public static final class Config extends SkillConfig {
    }
  }

  public static final class Temper extends SimpleAdaptation<AdaptationConfig> {
    public Temper(Id id) {
      super(id);
      registerConfiguration(AdaptationConfig.class);
    }

    @Override
    public void addStats(int level, StatLines lines) {
    }
  }

  public static final class Anvil extends Signature<Signature.Config> {
    public Anvil(MutationSlot slot) {
      super(slot);
      registerConfiguration(Signature.Config.class);
    }

    @Override
    public Outcome run(BlockUse use) {
      return next;
    }

    @Override
    public long cooldownMillis(int level) {
      return 0L;
    }
  }

  public static final class Muffled extends Signature<Signature.Config> {
    public Muffled(MutationSlot slot) {
      super(slot);
      registerConfiguration(Signature.Config.class);
    }

    @Override
    public Outcome run(BlockUse use) {
      return Outcome.INSTANT;
    }

    @Override
    public boolean quietVoice() {
      return true;
    }

    @Override
    public long cooldownMillis(int level) {
      return 0L;
    }
  }
}
