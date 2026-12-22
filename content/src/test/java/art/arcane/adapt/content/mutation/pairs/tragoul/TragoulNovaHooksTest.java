package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The Plague Nova hooks pairs call: burst hooks, the pre-burst listener, nova listeners and a burst for a death. */
class TragoulNovaHooksTest {
  private static final Id TEST = Id.adapt("test/nova_hooks");

  @TempDir
  Path data;

  private ThornsHitsBench hits;
  private PlagueNova plague;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillBlocking.class, "blocking");
    hits.learn(AbilitySlot.SECOND, 1);
    hits.bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    plague = hits.bench.upgrade("tragoul", PlagueNova.class, 1);
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    PlagueNova.onBurst(TEST, (PlayerRef owner, Loc at, double radius, double damage, boolean echo) -> {
    });
    hits.close();
  }

  @Test
  void aBurstHookHearsEachSpotBurst() {
    List<String> heard = new ArrayList<>();
    PlagueNova.onBurst(TEST, (PlayerRef owner, Loc at, double radius, double damage, boolean echo) ->
        heard.add(owner.name() + " " + radius + " " + damage + " " + echo));
    hits.zombie(5.5D);

    plague.burstAt(hits.bench.player, hits.bench.player.location(), 8D, 4D, true);
    hits.bench.advance(15);

    assertThat(heard).containsExactly(hits.bench.player.name() + " 8.0 4.0 true");
  }

  @Test
  void aBurstForADeathTellsTheListenersAndTakesTheirExtraDamage() {
    FakeLiving corpse = hits.zombie(3.5D);
    FakeLiving bystander = hits.zombie(5.5D);
    bystander.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bystander.setHealth(20D);
    corpse.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    List<LivingRef> before = new ArrayList<>();
    List<LivingRef> struck = new ArrayList<>();
    subscriptions.add(PlagueNova.beforeBurst((PlayerRef owner, LivingRef dead) -> before.add(dead)));
    subscriptions.add(PlagueNova.onNova(new PlagueNova.NovaListener() {
      @Override
      public double extraDamage(PlayerRef owner, LivingRef dead, LivingRef target) {
        return 2D;
      }

      @Override
      public void burst(PlayerRef owner, LivingRef dead, @Nullable ItemRef weapon, List<LivingRef> targets) {
        struck.addAll(targets);
      }
    }));

    plague.burst(hits.bench.player, corpse);
    hits.bench.advance(15);

    assertThat(before).containsExactly(corpse);
    assertThat(struck).contains(bystander);
    assertThat(bystander.damageTaken()).isCloseTo(plague.getNovaDamage(1, 20D) + 2D, within(1.0E-9D));
  }
}
