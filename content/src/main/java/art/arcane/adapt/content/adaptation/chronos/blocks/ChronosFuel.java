package art.arcane.adapt.content.adaptation.chronos.blocks;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.api.item.ItemCooldowns;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/**
 * Puts the clocks on cooldown, shown as the vanilla sweep. A clock already cooling down, from this or from Instant
 * Recall, cannot pay.
 */
public class ChronosFuel extends FuelBlock<ChronosFuel.Config> {
  private static final Id CLOCK = Id.minecraft("clock");
  private final ItemCooldowns clock = ItemCooldowns.forMaterial(CLOCK);

  public ChronosFuel() {
    super(SkillChronos.ID);
    registerConfiguration(Config.class);
    setIcon(CLOCK);
  }

  @Override
  public boolean canPay(FuelUse use) {
    PlayerRef player = use.player();
    return player.inventory().contains(CLOCK, 1) && !player.hasCooldown(CLOCK)
        && clock.isReady(player, getConfig().cooldownMillis);
  }

  @Override
  public boolean pay(FuelUse use) {
    clock.mark(use.player(), getConfig().cooldownMillis);
    return true;
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("seconds", Format.f(getConfig().cooldownMillis / 1000D, 1));
  }

  @ConfigDescription("A 20 s cooldown on your clock.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "How long the clock cools down, in milliseconds.", impact = "Higher values make the clock unusable for longer.")
    long cooldownMillis = 20_000L;
  }
}
