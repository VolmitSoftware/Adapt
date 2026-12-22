package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Taming, first ability: Silent Pack shares your cover with pets. */
class SilentPackTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHiddenOwnersPetCannotBeTargetedAndItsFirstBiteHitsHarder() {
    bench.ability("stealth", "taming", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "taming", AbilitySlot.FIRST, SilentPack.class)).isNotNull();
    hide();
    FakeLiving pet = pet(3.5D);
    StealthPairMob mob = StealthPairMob.at(bench.world, 5.5D, SignatureBench.Y, 0.5D);

    assertThat(PairTests.target(bench, mob, pet).isCancelled()).isTrue();
    assertThat(bite(pet, mob)).isEqualTo(6D);
    assertThat(bite(pet, mob)).as("second bite").isEqualTo(4D);
  }

  @Test
  void theTopLevelBiteGetsTheWholeMultiplier() {
    bench.ability("stealth", "taming", AbilitySlot.FIRST, 3);
    hide();
    FakeLiving pet = pet(3.5D);
    StealthPairMob mob = StealthPairMob.at(bench.world, 5.5D, SignatureBench.Y, 0.5D);

    assertThat(bite(pet, mob)).isEqualTo(8D);
  }

  @Test
  void aSeenOwnerOrAFarPetGetsNoCover() {
    bench.ability("stealth", "taming", AbilitySlot.FIRST, 3);
    FakeLiving pet = pet(3.5D);
    StealthPairMob mob = StealthPairMob.at(bench.world, 5.5D, SignatureBench.Y, 0.5D);
    assertThat(PairTests.target(bench, mob, pet).isCancelled()).as("seen").isFalse();

    hide();
    FakeLiving far = pet(20.5D);
    assertThat(PairTests.target(bench, mob, far).isCancelled()).as("far").isFalse();
  }

  private void hide() {
    bench.player.addEffect(EffectInstance.of(Id.minecraft("invisibility"), 200, 0));
  }

  private FakeLiving pet(double x) {
    FakeLiving pet = MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
    pet.setTameOwner(bench.player.uuid());
    return pet;
  }

  private double bite(FakeLiving pet, StealthPairMob mob) {
    return bench.adapt.post(new EntityDamageByEntityEvent(mob, pet, pet, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY)).damage();
  }

  @Test
  void theFirstBiteSendsItsOwnBiteCueAndNoAssassinate() {
    bench.ability("stealth", "taming", AbilitySlot.FIRST, 1);
    hide();
    FakeLiving pet = pet(3.5D);
    StealthPairMob mob = StealthPairMob.at(bench.world, 5.5D, SignatureBench.Y, 0.5D);
    List<AdaptEffectEvent> bites = StealthCueLog.cues(bench, "silent_pack_bite");
    List<AdaptEffectEvent> stabs = StealthCueLog.cues(bench, "assassinate");

    bite(pet, mob);

    assertThat(bites).singleElement().satisfies((AdaptEffectEvent event) -> assertThat(event.args().has("direction")).isFalse());
    assertThat(stabs).isEmpty();
  }
}
