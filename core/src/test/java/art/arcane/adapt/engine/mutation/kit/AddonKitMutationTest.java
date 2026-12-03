package art.arcane.adapt.engine.mutation.kit;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** A skill of another addon with its own kit mutates with a built-in skill in either order, as a built-in pair does. */
class AddonKitMutationTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class, ForgeSkill.class));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theAddonKitBuildsItsFuelAndUpgradesOnItsOwnSkill() {
    SimpleSkill<?> forge = (SimpleSkill<?>) adapt.core().getAdaptServer().getSkillRegistry().getSkill(ForgeSkill.ID);

    assertThat(Kits.of(forge)).isSameAs(forge.getMutationKit().orElseThrow());
    assertThat(SkillHost.of(forge).getFuel()).isInstanceOf(ForgeFuel.class);
    assertThat(SkillHost.of(forge).getFuel().getId().toString()).isEqualTo("kittest:forge/fuel");
    assertThat(SkillHost.of(forge).getUpgrades()).hasExactlyElementsOfTypes(Anvil.class, Tongs.class);
    assertThat(((Anvil) SkillHost.of(forge).getUpgrades().getFirst()).getSources()).containsExactly(Hammer.ID);
  }

  @Test
  void anUpgradeLendsALevelOnlyToTheOriginalsItFuses() {
    Bench bench = bench("Farrier");
    bench.kit().mutate("kittest:forge", "swords");
    Skill<?> skill = adapt.core().getAdaptServer().getSkillRegistry().getSkill(ForgeSkill.ID);
    SkillHost forge = SkillHost.of(skill);
    Adaptation<?> hammer = skill.getAdaptations().stream()
        .filter((Adaptation<?> adaptation) -> adaptation.getId().equals(Hammer.ID)).findFirst().orElseThrow();
    Adaptation<?> anvil = upgrade(forge, Anvil.ID);
    Adaptation<?> tongs = upgrade(forge, Tongs.ID);

    bench.profile().getData().getSkillLine("kittest:forge").setAdaptation(tongs, 1);
    assertThat(AdaptationHost.of(hammer).level(bench.profile())).as("an upgrade that only replaces lends nothing")
        .isZero();

    bench.profile().getData().getSkillLine("kittest:forge").setAdaptation(anvil, 1);
    assertThat(AdaptationHost.of(hammer).level(bench.profile())).as("the fusing upgrade lends a level").isPositive();
  }

  private static Adaptation<?> upgrade(SkillHost skill, Id id) {
    return skill.getUpgrades().stream().filter((Adaptation<?> upgrade) -> upgrade.getId().equals(id)).findFirst()
        .orElseThrow();
  }

  @Test
  void theAddonSkillMutatesWithABuiltInInEitherOrderAndBringsItsUpgrades() {
    Bench bench = bench("Smith");
    bench.kit().mutate("kittest:forge", "swords");
    assertUpgrades(bench.kit().mutated("kittest:forge", "swords"));

    Bench squire = bench("Squire");
    squire.kit().mutate("swords", "kittest:forge");
    assertUpgrades(squire.kit().mutated("swords", "kittest:forge"));
  }

  private void assertUpgrades(MutatedSkill mutated) {
    assertThat(mutated.getMutationAdaptations()).as("no signature claims a slot of this pair").isEmpty();
    Adaptation<?> anvil = SkillHost.of(adapt.core().getAdaptServer().getSkillRegistry().getSkill(ForgeSkill.ID))
        .getUpgrades().getFirst();
    assertThat(mutated.getAdaptations()).contains(anvil);
    assertThat(mutated.getAdaptations()).containsAll(SkillHost.of(adapt.core().getAdaptServer().getSkillRegistry()
        .getSkill(SkillSwords.ID)).getUpgrades());
  }

  private record Bench(FakePlayer player, AdaptPlayer profile, art.arcane.adapt.testkit.MutationKit kit) {
  }

  private Bench bench(String name) {
    FakePlayer player = platform.player(name, 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    AdaptPlayer profile = adapt.join(player);
    return new Bench(player, profile, new art.arcane.adapt.testkit.MutationKit(adapt, profile));
  }

  public static final class ForgeSkill extends SimpleSkill<ForgeSkill.Config> {
    public static final Id ID = Id.of("kittest", "forge");

    public ForgeSkill() {
      super(ID);
      registerConfiguration(Config.class);
      setIcon(Id.minecraft("anvil"));
      registerAdaptation(Hammer.ID, Hammer::new);
      registerMutationKit(MutationKit.builder()
          .fuel(ForgeFuel::new)
          .upgrade(Anvil.ID, Anvil::new, List.of(Hammer.ID), Set.of(Hammer.ID))
          .upgrade(Tongs.ID, Tongs::new, List.of(Hammer.ID), Set.of())
          .sounds(SoundPalette.of(Id.minecraft("entity.player.attack.nodamage"), Id.minecraft("block.tuff.hit"),
              Id.minecraft("entity.chicken.egg"), Id.minecraft("block.wooden_button.click_on")))
          .tint(Rgb.of(0x884422))
          .build());
    }

    @Override
    public boolean isEnabled() {
      return true;
    }

    public static final class Config extends SkillConfig {
    }
  }

  static final class Hammer extends SimpleAdaptation<AdaptationConfig> {
    static final Id ID = Id.of("kittest", "forge/hammer");

    Hammer() {
      super(ID);
      registerConfiguration(AdaptationConfig.class);
      setLocalizationKey("pickaxe.chisel");
    }

    @Override
    public void addStats(int level, StatLines lines) {
    }
  }

  static final class Anvil extends SkillUpgrade<SkillUpgrade.Config> {
    static final Id ID = Id.of("kittest", "forge/upgrade/anvil");

    Anvil() {
      super(ID);
      registerConfiguration(SkillUpgrade.Config.class);
      setLocalizationKey("pickaxe.chisel");
    }

    @Override
    public void addStats(int level, StatLines lines) {
    }
  }

  static final class Tongs extends SkillUpgrade<SkillUpgrade.Config> {
    static final Id ID = Id.of("kittest", "forge/upgrade/tongs");

    Tongs() {
      super(ID);
      registerConfiguration(SkillUpgrade.Config.class);
      setLocalizationKey("pickaxe.chisel");
    }

    @Override
    public void addStats(int level, StatLines lines) {
    }
  }

  static final class ForgeFuel extends FuelBlock<FuelBlock.Config> {
    ForgeFuel() {
      super(ForgeSkill.ID);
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
