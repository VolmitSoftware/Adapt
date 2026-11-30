package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Golemancy, first ability: Shared Field Notes lends the bonus to golems only. */
class SharedFieldNotesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillGolemancy.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTopLevelLendsTheWholeBonus() {
    SharedFieldNotes notes = learn(3);

    assertThat(notes.share(3)).isEqualTo(1D);
    assertThat(notes.share(1)).isEqualTo(0.5D);
  }

  @Test
  void aHitFromSomethingNotAGolemGetsNoBonus() {
    learn(3);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 2.5D, 0.5D);
    DiscoveryMob wolf = DiscoveryMob.pet(bench, bench.player, 1.5D, 0.5D);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), zombie.type(), 1D, 10D);

    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(zombie, wolf, wolf,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isEqualTo(4D);
  }

  @Test
  void theBountyStartsAtTheSecondLevel() {
    SharedFieldNotes notes = learn(1);

    assertThat(notes.getConfig().bountyFromLevel).isEqualTo(2);
  }

  private SharedFieldNotes learn(int level) {
    bench.ability("discovery", "golemancy", AbilitySlot.FIRST, level);
    bench.upgrade("discovery", ExplorersLuck.class, 1);
    return bench.handler("discovery", "golemancy", AbilitySlot.FIRST, SharedFieldNotes.class);
  }
}
