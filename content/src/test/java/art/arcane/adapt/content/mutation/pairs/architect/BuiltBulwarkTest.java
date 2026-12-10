package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.platform.entity.AttributeMod;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Discovery, first ability: Built Bulwark armors you by your nearby blocks. */
class BuiltBulwarkTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void yourBlocksNearbyGiveArmorByTheirHardness() {
    BuiltBulwark bulwark = rig.learn(AbilitySlot.FIRST, 1, BuiltBulwark.class);
    rig.bench.platform.items().hardness("obsidian", 50F, 1200F);
    rig.place(2, SignatureBench.Y, 2, "obsidian");

    assertThat(bulwark.armor(rig.bench.player, 1)).isPositive();
    assertThat(bulwark.armor(rig.bench.player, 3)).isGreaterThan(bulwark.armor(rig.bench.player, 1));
  }

  @Test
  void otherBlocksGiveNothing() {
    BuiltBulwark bulwark = rig.learn(AbilitySlot.FIRST, 3, BuiltBulwark.class);
    rig.bench.platform.items().hardness("obsidian", 50F, 1200F);
    rig.block(2, SignatureBench.Y, 2, "obsidian");

    assertThat(bulwark.armor(rig.bench.player, 3)).isZero();
  }

  @Test
  void unlearningTakesTheArmorAway() {
    armored();

    rig.bench.kit.learn("architect", "discovery", AbilitySlot.FIRST, 0);

    assertThat(bulwarkArmor()).isEmpty();
  }

  @Test
  void unmutatingTakesTheArmorAway() {
    armored();

    SkillMutations.unmutateAll(rig.bench.profile.getData(), "Builder");

    assertThat(bulwarkArmor()).isEmpty();
  }

  @Test
  void switchingTheAbilityOffTakesTheArmorAway() {
    BuiltBulwark bulwark = armored();
    MutationAdaptation ability = rig.bench.kit.adaptation("architect", "discovery", AbilitySlot.FIRST);

    assertThat(PlayerPreferences.set(ability, rig.bench.profile, CommonPreferences.ENABLED, CommonPreferences.Toggle.OFF)).isTrue();
    bulwark.onTick();
    rig.bench.advance(1);

    assertThat(bulwarkArmor()).isEmpty();
  }

  /** Learns the ability at level 1 beside a placed obsidian block and ticks it until the armor is on. */
  private BuiltBulwark armored() {
    BuiltBulwark bulwark = rig.learn(AbilitySlot.FIRST, 1, BuiltBulwark.class);
    rig.bench.platform.items().hardness("obsidian", 50F, 1200F);
    rig.place(2, SignatureBench.Y, 2, "obsidian");
    bulwark.onTick();
    rig.bench.advance(1);
    assertThat(bulwarkArmor()).isNotEmpty();
    return bulwark;
  }

  private List<AttributeMod> bulwarkArmor() {
    return rig.bench.player.modifiers(Attributes.ARMOR).stream()
        .filter((AttributeMod mod) -> mod.key().path().contains("bulwark"))
        .toList();
  }
}
