package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Stealth, third ability: Tuck and Vanish leaves a decoy where you roll. */
class TuckAndVanishTest {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRollLeavesADecoyTheHuntersFollow() {
    learn(1);
    AgilityMob hunter = AgilityMob.at(bench, "zombie", 4.5D, 0.5D);
    hunter.setTarget(bench.player);

    AgilityParents.fall(bench, 8F);

    assertThat(bench.player.effect(INVISIBILITY).durationTicks()).isEqualTo(20);
    assertThat(hunter.target()).isNotNull();
    StealthShadowDecoy shadows = (StealthShadowDecoy) bench.registry.getAdaptation(StealthShadowDecoy.ID);
    assertThat(StealthShadowDecoy.isDecoy(hunter.target())).isTrue();
    assertThat(shadows.actor(hunter.target())).isNotNull();
    assertThat(shadows.hasActiveDecoy(bench.player.uuid())).isFalse();
    bench.advance(21);
    assertThat(hunter.target().isValid()).isFalse();
  }

  @Test
  void theFallbackDecoyCannotBeBrokenLootedOrSaved() {
    learn(1);
    AgilityMob hunter = AgilityMob.at(bench, "zombie", 4.5D, 0.5D);
    hunter.setTarget(bench.player);

    AgilityParents.fall(bench, 8F);

    EntityRef decoy = hunter.target();
    assertThat(decoy.isPersistent()).isFalse();
    assertThat(decoy.isInvulnerable()).isTrue();
    assertThat(bench.world.armorStandStyle(decoy).locked()).isTrue();
  }

  @Test
  void aDiversionCanExpireWithoutRemovingTheOwnersSwappableDecoy() {
    learn(1);
    StealthShadowDecoy shadows = (StealthShadowDecoy) bench.registry.getAdaptation(StealthShadowDecoy.ID);
    EntityRef original = shadows.spawnDecoy(shadows, bench.player, 120, 8D, ignored -> { });
    EntityRef other = shadows.spawnDouble(shadows, bench.player, bench.player.location(), 5, 0, mob -> false, 1);
    assertThat(shadows.actor(other)).isNotNull();
    assertThat(shadows.activeDecoyAnchor(bench.player.uuid())).isSameAs(original);
    bench.advance(6);
    assertThat(shadows.actor(other)).isNull();
    assertThat(other.isValid()).isFalse();
    assertThat(original.isValid()).isTrue();
    assertThat(shadows.activeDecoyAnchor(bench.player.uuid())).isSameAs(original);
  }

  @Test
  void theTopLevelHidesLonger() {
    learn(3);

    AgilityParents.fall(bench, 8F);

    assertThat(bench.player.effect(INVISIBILITY).durationTicks()).isEqualTo(40);
  }

  @Test
  void aFallTooHighToRollLeavesNoDecoy() {
    learn(3);

    AgilityParents.fall(bench, 40F);

    assertThat(bench.player.hasEffect(INVISIBILITY)).isFalse();
  }

  private void learn(int level) {
    bench.ability("agility", "stealth", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
