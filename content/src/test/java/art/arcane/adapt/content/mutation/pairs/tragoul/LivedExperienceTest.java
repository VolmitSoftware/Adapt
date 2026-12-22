package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.ExperiencePoints;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LivedExperienceTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private LivedExperience shield;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillDiscovery.class));
    shield = (LivedExperience) bench.ability("tragoul", "discovery", AbilitySlot.THIRD, 3).getSignature();
    bench.upgrade("tragoul", CrimsonTide.class, 1);
    bench.player.setLevel(30);
    bench.player.setExpProgress(0F);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void onlyThePartOfAHitBelowHalfHealthCostsExperience() {
    bench.player.setHealth(12D);
    int before = heldPoints();
    EntityDamageEvent hit = hurt(DamageCause.MAGIC, 5D);

    assertThat(hit.damage()).isEqualTo(2D);
    assertThat(shield.spent(bench.player)).isEqualTo(3D);
    assertThat(before - heldPoints()).isEqualTo(30);
  }

  @Test
  void anExactHalfHealthLandingCostsNothing() {
    bench.player.setHealth(13D);
    int before = heldPoints();
    assertThat(hurt(DamageCause.MAGIC, 3D).damage()).isEqualTo(3D);
    assertThat(shield.spent(bench.player)).isZero();
    assertThat(heldPoints()).isEqualTo(before);
  }

  @Test
  void theVoidBypassesTheShieldEvenWithEnoughLevels() {
    bench.player.setHealth(5D);
    int before = heldPoints();
    assertThat(hurt(DamageCause.VOID, 8D).damage()).isEqualTo(8D);
    assertThat(heldPoints()).isEqualTo(before);
  }

  @Test
  void noLevelsOrProgressMeansFullDamage() {
    bench.player.setLevel(0);
    bench.player.setHealth(4D);
    assertThat(hurt(DamageCause.MAGIC, 5D).damage()).isEqualTo(5D);
    assertThat(shield.spent(bench.player)).isZero();
  }

  private int heldPoints() {
    int level = bench.player.level();
    return ExperiencePoints.pointsAt(level)
        + Math.round(bench.player.expProgress() * ExperiencePoints.pointsToNext(level));
  }

  private EntityDamageEvent hurt(DamageCause cause, double amount) {
    EntityDamageEvent hit = new EntityDamageEvent(bench.player, cause, Id.minecraft("magic"), amount,
        FinalDamage.IDENTITY);
    shield.on(hit);
    return hit;
  }
}
