package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BlazeStrideTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aTurnedAwayBurnPlatesYouWithArmor() {
    nether.learn(AbilitySlot.FIRST, 1, BlazeStride.class);

    warded();
    nether.bench.advance(1);

    assertThat(nether.bench.player.attributeValue(Attributes.ARMOR)).isGreaterThan(nether.bench.player.attributeBase(Attributes.ARMOR));
  }

  @Test
  void platesStopAtTheLevelCap() {
    BlazeStride ability = nether.learn(AbilitySlot.FIRST, 1, BlazeStride.class);
    double base = nether.bench.player.attributeBase(Attributes.ARMOR);
    for (int i = 0; i < 5; i++) {
      warded();
    }
    nether.bench.advance(1);

    assertThat(nether.bench.player.attributeValue(Attributes.ARMOR) - base).isEqualTo(ability.getConfig().maxArmorByLevel[0]);
  }

  @Test
  void burnsTurnedAwayAtTheCapKeepThePlatesOn() {
    BlazeStride ability = nether.learn(AbilitySlot.FIRST, 1, BlazeStride.class);
    double base = nether.bench.player.attributeBase(Attributes.ARMOR);
    for (int i = 0; i < 2; i++) {
      warded();
    }
    nether.bench.advance(60);
    warded();
    nether.bench.advance(60);

    assertThat(nether.bench.player.attributeValue(Attributes.ARMOR) - base).isEqualTo(ability.getConfig().maxArmorByLevel[0]);
  }

  @Test
  void aBurnThatLandsGivesNoPlate() {
    nether.learn(AbilitySlot.FIRST, 3, BlazeStride.class);
    NetherBench.disable(Id.adapt("nether/fire_resist"));
    double base = nether.bench.player.attributeValue(Attributes.ARMOR);

    nether.bench.adapt.post(new EntityDamageEvent(nether.bench.player, DamageCause.FIRE_TICK, Id.minecraft("on_fire"), 1D,
        FinalDamage.IDENTITY));
    nether.bench.advance(1);

    assertThat(nether.bench.player.attributeValue(Attributes.ARMOR)).isEqualTo(base);
  }

  private void warded() {
    EntityDamageEvent burn = new EntityDamageEvent(nether.bench.player, DamageCause.FIRE_TICK, Id.minecraft("on_fire"), 1D,
        FinalDamage.IDENTITY);
    burn.setCancelled(true);
    nether.bench.adapt.post(burn);
  }
}
