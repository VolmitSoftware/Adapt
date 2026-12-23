package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BankedEmbersTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillUnarmed.class, "unarmed");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void heatBanksAChargeTheNextPunchSpends() {
    nether.learn(AbilitySlot.FIRST, 1, BankedEmbers.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    heat();

    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 4D, false).damage()).isEqualTo(6D);
    assertThat(zombie.fireTicks()).isPositive();
    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }

  @Test
  void chargesBankNoFasterThanTheirInterval() {
    BankedEmbers ability = nether.learn(AbilitySlot.FIRST, 3, BankedEmbers.class);
    heat();
    heat();
    assertThat(ability.charges(nether.bench.player)).isEqualTo(1);

    ability.getConfig().chargeMillis = 0L;
    heat();
    assertThat(ability.charges(nether.bench.player)).isEqualTo(2);
  }

  @Test
  void withoutHeatAPunchIsPlain() {
    nether.learn(AbilitySlot.FIRST, 3, BankedEmbers.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);

    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }

  @Test
  void whereNoLayerIsWornAClientWithTheModSeesTheChargeAsFlamesAtTheFeet() {
    nether.learn(AbilitySlot.FIRST, 1, BankedEmbers.class);
    CueClients clients = CueClients.install(nether.bench.adapt, nether.bench.player);

    heat();

    assertThat(clients.cues(nether.bench.player)).containsOnlyOnce(ElementLooks.FLAMES);
  }

  private void heat() {
    nether.bench.adapt.post(new EntityDamageEvent(nether.bench.player, DamageCause.FIRE, Id.minecraft("in_fire"), 1D,
        FinalDamage.IDENTITY));
  }
}
