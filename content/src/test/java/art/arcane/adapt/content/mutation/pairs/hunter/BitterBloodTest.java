package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static art.arcane.adapt.content.mutation.pairs.hunter.BrewingHunterKit.BLINDNESS;
import static art.arcane.adapt.content.mutation.pairs.hunter.BrewingHunterKit.POISON;
import static art.arcane.adapt.content.mutation.pairs.hunter.BrewingHunterKit.SLOWNESS;
import static art.arcane.adapt.content.mutation.pairs.hunter.BrewingHunterKit.WEAKNESS;
import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Brewing, third ability: Bitter Blood hands the Hunter's worst effects to whoever sets off a frenzy. */
class BitterBloodTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private final List<BloodFrenzy.Grant> grants = new ArrayList<>();
  private Subscription frenzies = Subscription.NONE;
  private List<AdaptEffectEvent> cues;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "brewing", SkillBrewing.class);
    BrewingHunterKit.registries(hunter.bench.platform);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    hunter.bench.upgrade("brewing", WitchsShelf.class, 1);
    hunter.bench.player.setHealth(14D);
    frenzies = BloodFrenzy.onFrenzy(grants::add);
    cues = hunter.cues(HunterPairCues.BITTER_BLOOD);
  }

  @AfterEach
  void stop() {
    frenzies.cancel();
    hunter.close();
  }

  private void learn(int level) {
    hunter.relearn(AbilitySlot.THIRD, level);
  }

  private void give(EffectInstance... effects) {
    for (EffectInstance effect : effects) {
      hunter.bench.player.addEffect(effect);
    }
  }

  private HunterMob hitByZombie() {
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    hunter.struckBy(zombie, 2D);
    hunter.bench.advance(2);
    return zombie;
  }

  @Test
  void theWorstEffectMovesFromTheHunterToTheAttacker() {
    learn(1);
    give(EffectInstance.of(POISON, 300, 1), EffectInstance.of(WEAKNESS, 900, 0));

    HunterMob zombie = hitByZombie();

    assertThat(grants).hasSize(1);
    assertThat(hunter.bench.player.hasEffect(WEAKNESS)).isFalse();
    assertThat(zombie.effect(WEAKNESS).durationTicks()).isBetween(880, 900);
    assertThat(hunter.bench.player.hasEffect(POISON)).isTrue();
    assertThat(zombie.hasEffect(POISON)).isFalse();
    assertThat(cues).hasSize(1);
  }

  @Test
  void theThirdLevelMovesTwoEffectsAndRaisesTheirAmplifier() {
    learn(3);
    give(EffectInstance.of(POISON, 300, 1), EffectInstance.of(WEAKNESS, 900, 0), EffectInstance.of(SLOWNESS, 100, 0));

    HunterMob zombie = hitByZombie();

    assertThat(zombie.effect(WEAKNESS).amplifier()).isEqualTo(1);
    assertThat(zombie.effect(POISON).amplifier()).isEqualTo(2);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
    assertThat(hunter.bench.player.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void theAmplifierStaysTheSameBelowTheThirdLevel() {
    learn(2);
    give(EffectInstance.of(POISON, 300, 1));

    HunterMob zombie = hitByZombie();

    assertThat(zombie.effect(POISON).amplifier()).isEqualTo(1);
  }

  @Test
  void bloodFrenzysOwnHungerStaysWithTheHunter() {
    learn(3);
    give(EffectInstance.of(POISON, 300, 0));

    HunterMob zombie = hitByZombie();

    assertThat(hunter.bench.player.hasEffect(HunterStruck.HUNGER)).isTrue();
    assertThat(zombie.hasEffect(HunterStruck.HUNGER)).isFalse();
  }

  @Test
  void nothingMovesWithoutAHarmfulEffect() {
    learn(1);

    hitByZombie();

    assertThat(grants).hasSize(1);
    assertThat(cues).isEmpty();
  }

  @Test
  void effectsPassedToAPlayerLastAtMostTenSeconds() {
    learn(1);
    give(EffectInstance.of(WEAKNESS, 1200, 0));
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D,
        SignatureBench.Y, 2.5D)));

    hunter.bench.adapt.post(new EntityDamageByEntityEvent(hunter.bench.player, rival, rival, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));
    hunter.bench.advance(2);

    assertThat(rival.effect(WEAKNESS).durationTicks()).isLessThanOrEqualTo(200);
    assertThat(hunter.bench.player.hasEffect(WEAKNESS)).isFalse();
  }

  @Test
  void aSecondFrenzyInsideTheCooldownReturnsNothing() {
    learn(1);
    give(EffectInstance.of(POISON, 300, 0), EffectInstance.of(BLINDNESS, 200, 0));
    HunterMob first = hitByZombie();
    BitterBlood blood = (BitterBlood) hunter.bench.kit.adaptation("hunter", "brewing", AbilitySlot.THIRD).getSignature();

    boolean ready = hunter.bench.ready(blood);

    assertThat(first.hasEffect(POISON)).isTrue();
    assertThat(ready).isFalse();
    assertThat(blood.cooldownMillis(1)).isEqualTo(6_000L);
    assertThat(blood.cooldownMillis(3)).isEqualTo(4_000L);
  }

  @Test
  void aProtectedAttackerKeepsTheEffectsOnTheHunter() {
    learn(1);
    give(EffectInstance.of(POISON, 300, 0));
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D,
        SignatureBench.Y, 2.5D)));
    Protector noPvp = new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.PVP;
      }
    };
    AdaptApi.protection().register(noPvp);
    try {
      hunter.bench.adapt.post(new EntityDamageByEntityEvent(hunter.bench.player, rival, rival, DamageCause.ENTITY_ATTACK,
          Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));
      hunter.bench.advance(2);
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }

    assertThat(rival.hasEffect(POISON)).isFalse();
    assertThat(hunter.bench.player.hasEffect(POISON)).isTrue();
  }
}
