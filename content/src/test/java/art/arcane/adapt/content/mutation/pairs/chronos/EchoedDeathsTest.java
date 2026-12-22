package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Trag'oul, first ability: an Instant Recall replays the Corpse Explosions of recent kills. */
class EchoedDeathsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench recall;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillTragOul.class));
    recall = new RecallKitBench(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRecentKillExplodesAgainAtFortyPercent() {
    bench.ability("chronos", "tragoul", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("chronos", "tragoul", AbilitySlot.FIRST, EchoedDeaths.class)).isNotNull();
    FakeLiving survivor = MutationKit.zombie(bench.world, 21.5D, SignatureBench.Y, 0.5D);
    recall.mark();
    kill(20.5D);

    recall.recall();

    assertThat(survivor.damageTaken()).isCloseTo(oneEcho(survivor) * 0.4D, within(1.0E-9D));
  }

  @Test
  void eachLevelReplaysOnlyItsCapOfKills() {
    bench.ability("chronos", "tragoul", AbilitySlot.FIRST, 1);
    FakeLiving survivor = MutationKit.zombie(bench.world, 21.5D, SignatureBench.Y, 0.5D);
    recall.mark();
    for (int kill = 0; kill < 5; kill++) {
      kill(20.5D);
    }

    recall.recall();

    assertThat(survivor.damageTaken()).isCloseTo(oneEcho(survivor) * 0.4D * 3D, within(1.0E-9D));
  }

  @Test
  void withoutKillsNothingIsHurt() {
    bench.ability("chronos", "tragoul", AbilitySlot.FIRST, 3);
    FakeLiving survivor = MutationKit.zombie(bench.world, 21.5D, SignatureBench.Y, 0.5D);
    recall.mark();

    recall.recall();

    assertThat(survivor.damageTaken()).isZero();
  }

  @Test
  void eachBlastSendsItsRadiusAndDrawsBloodAndBoneForViewersWithoutCues() {
    bench.ability("chronos", "tragoul", AbilitySlot.FIRST, 1);
    recall.mark();
    kill(20.5D);
    List<AdaptEffectEvent> blasts = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && Id.adapt("chronos/echoed_deaths").equals(event.cue())) {
        blasts.add(event);
      }
    });
    bench.platform.fx().clear();

    recall.recall();
    bench.advance(20);

    TragoulCorpseExplosion explosion = (TragoulCorpseExplosion) bench.registry.getAdaptation(TragoulCorpseExplosion.ID);
    assertThat(blasts).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.args().number("radius", 0D)).isEqualTo(explosion.getRadius(1));
      assertThat(event.args().has("tint")).isFalse();
    });
    assertThat(bench.platform.fx().particles()).noneMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("soul"))
        || p.spec().type().equals(Id.minecraft("damage_indicator")));
  }

  private double oneEcho(FakeLiving like) {
    TragoulCorpseExplosion explosion = (TragoulCorpseExplosion) bench.registry.getAdaptation(TragoulCorpseExplosion.ID);
    return explosion.getNovaDamage(1, like.maxHealth());
  }

  private void kill(double x) {
    Victim victim = bench.world.add(new Victim(new Loc(bench.world, x, SignatureBench.Y, 0.5D), bench.player));
    victim.setDead(true);
    bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }

  private static final class Victim extends FakeLiving {
    private final PlayerRef killer;

    private Victim(Loc at, PlayerRef killer) {
      super(Id.minecraft("zombie"), at);
      this.killer = killer;
      trait(EntityTrait.ENEMY);
    }

    @Override
    public PlayerRef killer() {
      return killer;
    }
  }
}
