package art.arcane.adapt.engine.addon;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.AdaptAddon;
import art.arcane.adapt.api.addon.AddonHandle;
import art.arcane.adapt.api.addon.AddonState;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.text.MessageBundle;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.mutation.pairs.crafting.FeltLining;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.mutation.pair.PairRegistry;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestKits;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pair content declared by addons through the public registrar: a pair of a built-in and an addon skill, a pair of
 * two addon skills, an addon skill leading a built-in one, and the refusals of a second holder and of a duplicate claim. A slot
 * without a signature is not offered.
 */
class PairContentTest {
  static final Id SWORDS = Id.adapt("swords");
  static final Id STEALTH = Id.adapt("stealth");
  static final Id CRAFTING = Id.adapt("crafting");
  static final Id SMITHING = Id.of("forge", "smithing");
  static final Id WEAVING = Id.of("loom", "weaving");
  static final Id CARVING = Id.of("rival", "carving");
  static final MutationSlot SWORDS_SMITHING = slot(SWORDS, SMITHING, AbilitySlot.FIRST);
  static final MutationSlot SWORDS_SMITHING_SECOND = slot(SWORDS, SMITHING, AbilitySlot.SECOND);
  static final MutationSlot SMITHING_WEAVING = slot(SMITHING, WEAVING, AbilitySlot.FIRST);
  static final MutationSlot SMITHING_CRAFTING = slot(SMITHING, CRAFTING, AbilitySlot.FIRST);

  @TempDir
  Path data;

  private TestAdapt adapt;

  @AfterEach
  void stop() {
    if (adapt != null) {
      adapt.close();
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }

  @Test
  void aBuiltInAndAnAddonSkillPairTakesTheAddonsSignaturesAndName() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of(SkillSwords.class, SkillStealth.class, SkillCrafting.class));

    AddonHandle forge = AdaptApi.addons().install(new Forge());

    assertThat(forge.state()).isEqualTo(AddonState.ACTIVE);
    PairRegistry pairs = pairs();
    assertThat(pairs.signature(SWORDS_SMITHING).orElseThrow().owner()).isEqualTo("forge");
    assertThat(pairs.name(SWORDS_SMITHING.pair()).orElseThrow().value().resolve()).isEqualTo("Bladesmith");
    assertThat(pairs.signature(SMITHING_CRAFTING).orElseThrow().owner()).isEqualTo("forge");
    assertThat(pairs.signature(slot(CRAFTING, STEALTH, AbilitySlot.FIRST)).orElseThrow().owner()).isEqualTo("adapt");

    Adaptation<?> signature = AdaptApi.content().mutated(SWORDS_SMITHING).orElseThrow();
    assertThat(signature).isInstanceOf(Anvil.class);
    assertThat(signature.getId()).isEqualTo(Id.adapt("mutated/swords/forge/smithing/signature/first"));
    assertThat(((Signature<?>) signature).getSlot()).isEqualTo(SWORDS_SMITHING);
    assertThat(AdaptApi.content().owner(SMITHING)).contains("forge");
    assertThat(AdaptApi.content().mutated(SWORDS_SMITHING_SECOND)).isEmpty();
    assertThat(AdaptApi.content().mutated(slot(CRAFTING, STEALTH, AbilitySlot.FIRST))).get()
        .isInstanceOf(FeltLining.class);
    assertThat(AdaptApi.content().mutated(SMITHING_CRAFTING)).get().isInstanceOf(Anvil.class);
    assertThat(adapt.core().getAdaptServer().getSkillRegistry().getMutatedSkill(SWORDS_SMITHING.pair())
        .getMutationAdaptations()).hasSize(1);
  }

  @Test
  void twoAddonSkillsPairOnceBothAreRegisteredAndUninstallWithdrawsTheClaims() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of(SkillSwords.class));

    AddonHandle loom = AdaptApi.addons().install(new Loom());

    assertThat(loom.state()).isEqualTo(AddonState.ACTIVE);
    assertThat(pairs().signature(SMITHING_WEAVING).orElseThrow().owner()).isEqualTo("loom");
    assertThat(AdaptApi.content().mutated(SMITHING_WEAVING)).isEmpty();

    AddonHandle forge = AdaptApi.addons().install(new Forge());

    Adaptation<?> shuttle = AdaptApi.content().mutated(SMITHING_WEAVING).orElseThrow();
    assertThat(shuttle).isInstanceOf(Shuttle.class);
    assertThat(shuttle.getId()).isEqualTo(Id.of("forge", "mutated/smithing/loom/weaving/signature/first"));
    assertThat(pairs().name(SMITHING_WEAVING.pair()).orElseThrow().owner()).isEqualTo("loom");

    forge.uninstall();

    assertThat(AdaptApi.content().mutated(SMITHING_WEAVING)).isEmpty();
    assertThat(pairs().signature(SMITHING_WEAVING)).isPresent();
    assertThat(pairs().signature(SWORDS_SMITHING)).isEmpty();
    long withLoom = pairs().revision();

    loom.uninstall();

    assertThat(pairs().revision()).isGreaterThan(withLoom);
    assertThat(pairs().signature(SMITHING_WEAVING)).isEmpty();
    assertThat(pairs().name(SMITHING_WEAVING.pair())).isEmpty();
  }

  @Test
  void aSecondProviderOfAClaimIsRefusedWholeAndTheRefusalNamesBoth() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of(SkillSwords.class));
    AdaptApi.addons().install(new Forge());

    AddonHandle rival = AdaptApi.addons().install(new Rival());

    assertThat(rival.state()).isEqualTo(AddonState.REJECTED);
    assertThat(rival.rejection()).get().asString().contains("forge").contains("rival")
        .contains(SWORDS_SMITHING.toString());
    assertThat(AdaptApi.content().skill(CARVING)).isEmpty();
    assertThat(pairs().signature(SWORDS_SMITHING).orElseThrow().owner()).isEqualTo("forge");
  }

  @Test
  void aDuplicateClaimInOneAddonRefusesTheAddon() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of(SkillSwords.class));

    AddonHandle twice = AdaptApi.addons().install(new Twice());

    assertThat(twice.state()).isEqualTo(AddonState.REJECTED);
    assertThat(twice.rejection()).get().asString().contains("twice").contains(SMITHING_CRAFTING.toString());
    assertThat(pairs().signature(SMITHING_CRAFTING)).isEmpty();
  }

  private PairRegistry pairs() {
    return adapt.core().getAdaptServer().getSkillRegistry().getPairRegistry();
  }

  static MutationSlot slot(Id lead, Id partner, AbilitySlot ability) {
    return new MutationSlot(new SkillPair(lead, partner), ability);
  }

  /** Smithing, with a signature on its pair with Swords, a name for it, and a signature leading Crafting. */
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
          .message("pair.forge.smithing.adapt.crafting.first.name", "Forged Cut")
          .message("pair.forge.smithing.adapt.crafting.first.description", "A quiet cut, forged.")
          .message("mutation.bladesmith", "Bladesmith")
          .build());
      registrar.skill(SMITHING, () -> new PlainSkill(SMITHING, "temper"));
      registrar.signature(SWORDS, SMITHING, AbilitySlot.FIRST, Anvil::new);
      registrar.pairName(SWORDS, SMITHING, Text.key("forge.mutation.bladesmith"));
      registrar.signature(SMITHING, CRAFTING, AbilitySlot.FIRST, Anvil::new);
    }
  }

  /** Weaving, with the signature and name of its pair with Smithing, another addon's skill. */
  static final class Loom implements AdaptAddon {
    @Override
    public String namespace() {
      return "loom";
    }

    @Override
    public void register(ContentRegistrar registrar) {
      registrar.messages(MessageBundle.builder()
          .message("skill.weaving.name", "Weaving")
          .message("skill.weaving.description", "Make cloth.")
          .message("adaptation.weaving.weft.name", "Weft")
          .message("adaptation.weaving.weft.description", "Pull a thread.")
          .message("pair.forge.smithing.loom.weaving.first.name", "Shuttle")
          .message("pair.forge.smithing.loom.weaving.first.description", "The shuttle strikes.")
          .message("mutation.loomsmith", "Loomsmith")
          .build());
      registrar.skill(WEAVING, () -> new PlainSkill(WEAVING, "weft"));
      registrar.signature(SMITHING, WEAVING, AbilitySlot.FIRST, Shuttle::new);
      registrar.pairName(SMITHING, WEAVING, Text.key("loom.mutation.loomsmith"));
    }
  }

  /** A skill of its own and a signature on the slot Forge holds. */
  static final class Rival implements AdaptAddon {
    @Override
    public String namespace() {
      return "rival";
    }

    @Override
    public void register(ContentRegistrar registrar) {
      registrar.skill(CARVING, () -> new PlainSkill(CARVING, "notch"));
      registrar.signature(SWORDS, SMITHING, AbilitySlot.FIRST, Anvil::new);
    }
  }

  /** The same slot's signature twice. */
  static final class Twice implements AdaptAddon {
    @Override
    public String namespace() {
      return "twice";
    }

    @Override
    public void register(ContentRegistrar registrar) {
      registrar.signature(SMITHING, CRAFTING, AbilitySlot.FIRST, Anvil::new);
      registrar.signature(SMITHING, CRAFTING, AbilitySlot.FIRST, Shuttle::new);
    }
  }

  public static final class PlainSkill extends SimpleSkill<PlainSkill.Config> {
    public PlainSkill(Id id, String adaptation) {
      super(id);
      registerConfiguration(Config.class);
      setColor(Rgb.of(0x8A6D3B));
      setIcon(Id.minecraft("anvil"));
      Id child = Id.of(id.namespace(), id.path() + "/" + adaptation);
      registerAdaptation(child, () -> new Plain(child));
      registerMutationKit(TestKits.open(id));
    }

    public static final class Config extends SkillConfig {
    }
  }

  public static final class Plain extends SimpleAdaptation<AdaptationConfig> {
    public Plain(Id id) {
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
      return Outcome.INSTANT;
    }

    @Override
    public long cooldownMillis(int level) {
      return 0L;
    }
  }

  public static final class Shuttle extends Signature<Signature.Config> {
    public Shuttle(MutationSlot slot) {
      super(slot);
      registerConfiguration(Signature.Config.class);
    }

    @Override
    public Outcome run(BlockUse use) {
      return Outcome.INSTANT;
    }

    @Override
    public long cooldownMillis(int level) {
      return 0L;
    }
  }
}
