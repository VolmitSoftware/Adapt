package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Golemancy, first ability: Shared Field Notes lends the banked bonus to your golems, several times over. */
class SharedFieldNotesTest {
  private static final double BANK = 1D;
  private static final double BASE = 4D;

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
  void aGolemHitOnABankedSpeciesGainsTheBonusTwiceOverAtLevelOne() {
    learn(1);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 2.5D, 0.5D);
    bank(zombie);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(3.5D, 0.5D);

      assertThat(hit(zombie, golem).damage()).isEqualTo(BASE + BANK * 2D);
    }
  }

  @Test
  void aHigherLevelMultipliesTheBonusMore() {
    SharedFieldNotes notes = learn(3);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 2.5D, 0.5D);
    bank(zombie);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(3.5D, 0.5D);

      assertThat(notes.share(3)).isGreaterThan(notes.share(1));
      assertThat(hit(zombie, golem).damage()).isEqualTo(BASE + BANK * 4D);
    }
  }

  @Test
  void anUnstudiedSpeciesGetsNothing() {
    learn(3);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 2.5D, 0.5D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(3.5D, 0.5D);

      assertThat(hit(zombie, golem).damage()).isEqualTo(BASE);
    }
  }

  @Test
  void aStrangersGolemGetsNothing() {
    learn(3);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 2.5D, 0.5D);
    bank(zombie);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob stranger = golems.stranger(3.5D, 0.5D);

      assertThat(hit(zombie, stranger).damage()).isEqualTo(BASE);
    }
  }

  @Test
  void aGolemHitOnAPlayerGetsNoBonus() {
    learn(3);
    PlayerRef rival = bench.platform.player("Rival", 2.5D, SignatureBench.Y, 0.5D);
    bench.adapt.join(rival);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(3.5D, 0.5D);

      assertThat(hit(rival, golem).damage()).isEqualTo(BASE);
    }
  }

  @Test
  void theGuardStartsAtTheSecondLevel() {
    learn(1);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 2.5D, 0.5D);
    bank(zombie);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(3.5D, 0.5D);

      assertThat(hit(golem, zombie).damage()).isEqualTo(BASE);
    }
    bench.close();
    start();
    learn(2);
    DiscoveryMob again = DiscoveryMob.zombie(bench, 2.5D, 0.5D);
    bank(again);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(3.5D, 0.5D);

      assertThat(hit(golem, again).damage()).isEqualTo(BASE - BANK);
    }
  }

  @Test
  void aNaturalGolemKillBanksTheSpeciesAtLevelOne() {
    learn(1);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 2.5D, 0.5D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(3.5D, 0.5D);

      kill(zombie, golem);
      bench.advance(2);

      assertThat(SpeciesNotes.bankedBonus(PlayerApi.profile(bench.profile), zombie.type(), Double.MAX_VALUE)).isGreaterThan(0D);
    }
  }

  @Test
  void aSecondLevelGolemKillCountsTheKillAndPaysTheBounty() {
    learn(2);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 2.5D, 0.5D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(3.5D, 0.5D);

      kill(zombie, golem);
      bench.advance(2);

      assertThat(SpeciesNotes.kills(PlayerApi.profile(bench.profile), zombie.type())).isEqualTo(1);
    }
  }

  @Test
  void aFarmedGolemKillBanksNothing() {
    learn(3);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 2.5D, 0.5D);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(3.5D, 0.5D);

      kill(zombie, golem);
      bench.advance(2);

      assertThat(SpeciesNotes.bankedBonus(PlayerApi.profile(bench.profile), zombie.type(), Double.MAX_VALUE)).isZero();
      assertThat(SpeciesNotes.kills(PlayerApi.profile(bench.profile), zombie.type())).isZero();
    }
  }

  private SharedFieldNotes learn(int level) {
    bench.ability("discovery", "golemancy", AbilitySlot.FIRST, level);
    bench.upgrade("discovery", ExplorersLuck.class, 1);
    return bench.handler("discovery", "golemancy", AbilitySlot.FIRST, SharedFieldNotes.class);
  }

  private void bank(LivingRef species) {
    SpeciesNotes.record(PlayerApi.profile(bench.profile), species.type(), BANK, 10D);
  }

  private EntityDamageByEntityEvent hit(LivingRef victim, EntityRef damager) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, damager, damager, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), BASE, false, FinalDamage.IDENTITY));
  }

  private void kill(LivingRef victim, EntityRef golem) {
    bench.adapt.post(new EntityDeathEvent(victim, null, golem, golem, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }
}
