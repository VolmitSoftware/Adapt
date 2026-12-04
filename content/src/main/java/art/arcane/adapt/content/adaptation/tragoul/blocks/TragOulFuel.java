package art.arcane.adapt.content.adaptation.tragoul.blocks;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** The player's own health, never their last half heart; taken directly, so no damage event or knockback follows. */
public class TragOulFuel extends FuelBlock<TragOulFuel.Config> {
  public TragOulFuel() {
    super(SkillTragOul.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("crimson_fungus"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    return use.player().health() - getConfig().health >= 1D;
  }

  @Override
  public boolean pay(FuelUse use) {
    PlayerRef player = use.player();
    int health = getConfig().health;
    return use.payer().payHealthCost(player, "fuel", health, () -> {
      if (player.health() - health < 1D) {
        return false;
      }
      player.setHealth(player.health() - health);
      return true;
    });
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("hearts", Format.f(getConfig().health / 2D, 1), "floor", Format.f((getConfig().health + 1D) / 2D, 1));
  }

  @ConfigDescription("1 heart of your own health.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Health taken per use.", impact = "Higher values cost more health.")
    int health = 2;
  }
}
