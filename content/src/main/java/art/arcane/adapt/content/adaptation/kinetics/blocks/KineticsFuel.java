package art.arcane.adapt.content.adaptation.kinetics.blocks;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSoftCatch;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** Spends the fall built up mid-air: the fall distance resets, so the landing does no damage. */
public class KineticsFuel extends FuelBlock<KineticsFuel.Config> {
  public KineticsFuel() {
    super(SkillKinetics.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("hay_block"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    PlayerRef player = use.player();
    return !player.isOnGround() && !player.isFlying() && player.fallDistance() >= getConfig().minFallDistance
        && player.foodLevel() >= getConfig().hunger;
  }

  @Override
  public boolean pay(FuelUse use) {
    PlayerRef player = use.player();
    if (player.fallDistance() < getConfig().minFallDistance || !payHunger(use, getConfig().hunger)) {
      return false;
    }
    player.setFallDistance(0F);
    KineticsSoftCatch.cushionFx(this, player, player.location());
    return true;
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("fall", Format.f(getConfig().minFallDistance, 1), "hunger", String.valueOf(getConfig().hunger));
  }

  @ConfigDescription("A fall of 2+ blocks and 2 points of hunger (the landing is cancelled).")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Fall distance needed before it can be spent, in blocks.", impact = "Higher values ask for a longer fall.")
    double minFallDistance = 2D;
    @ConfigDoc(value = "Hunger points taken per use.", impact = "Higher values cost more food.")
    int hunger = 2;
  }
}
