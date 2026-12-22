package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.engine.platform.EngineLastDamage;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Taming, third ability: Pack Notes credits pet kills to your Field Notes. */
class PackNotesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob wolf;
  private DiscoveryMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillTaming.class));
    wolf = DiscoveryMob.pet(bench, bench.player, 2.5D, 0.5D);
    zombie = DiscoveryMob.zombie(bench, 3.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPetKillBanksTheSpeciesAtTheTopLevel() {
    learn(3);

    killedByWolf();

    assertThat(SpeciesNotes.bankedBonus(PlayerApi.profile(bench.profile), zombie.type(), 99D)).isPositive();
  }

  @Test
  void aPetKillTheServerCreditsToTheOwnerStillBanksThroughPackNotes() {
    learn(3);

    killedByWolfCreditedToOwner();

    assertThat(SpeciesNotes.bankedBonus(PlayerApi.profile(bench.profile), zombie.type(), 99D)).isPositive();
  }

  @Test
  void aPetKillCreditedToTheOwnerBanksNothingWithoutPackNotes() {
    bench.kit.mutate("discovery", "taming");
    bench.upgrade("discovery", ExplorersLuck.class, 1);

    killedByWolfCreditedToOwner();

    assertThat(SpeciesNotes.bankedBonus(PlayerApi.profile(bench.profile), zombie.type(), 99D)).isZero();
  }

  @Test
  void theFirstLevelCountsThreeQuartersOfPetKills() {
    PackNotes notes = learn(1);

    assertThat(notes.share(1)).isEqualTo(0.75D);
    assertThat(notes.share(3)).isEqualTo(1D);
  }

  @Test
  void aPlayerWhoHasNotLearnedItBanksNothing() {
    bench.kit.mutate("discovery", "taming");
    bench.upgrade("discovery", ExplorersLuck.class, 1);

    killedByWolf();

    assertThat(SpeciesNotes.bankedBonus(PlayerApi.profile(bench.profile), zombie.type(), 99D)).isZero();
  }

  private PackNotes learn(int level) {
    bench.ability("discovery", "taming", AbilitySlot.THIRD, level);
    bench.upgrade("discovery", ExplorersLuck.class, 1);
    return bench.handler("discovery", "taming", AbilitySlot.THIRD, PackNotes.class);
  }

  private void killedByWolfCreditedToOwner() {
    zombie.setKiller(bench.player);
    zombie.setLastDamage(new EngineLastDamage(DamageCause.ENTITY_ATTACK, wolf, 4D));
    bench.adapt.post(new EntityDeathEvent(zombie, bench.player, wolf, wolf, DamageCause.ENTITY_ATTACK, List.of(), 0));
    bench.advance(2);
  }

  private void killedByWolf() {
    bench.adapt.post(new EntityDeathEvent(zombie, null, wolf, wolf, DamageCause.ENTITY_ATTACK, List.of(), 0));
    bench.advance(2);
  }
}
