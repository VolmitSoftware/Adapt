package com.example.geology;

import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextKeys;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/** What Geology brings to every mutation: its words, the Fuel partner upgrades spend, its sounds and its tint. */
public final class GeologyKit {
  private GeologyKit() {
  }

  public static MutationKit create() {
    String skill = TextKeys.skill(GeologyAddon.GEOLOGY);
    return MutationKit.builder()
        .words(Text.key(skill + ".mutated.noun"), Text.key(skill + ".mutated.adjective"))
        .fuel(Fuel::new)
        .sounds(SoundPalette.of(Sounds.BLOCK_STONE_BREAK, Sounds.BLOCK_DEEPSLATE_BREAK,
            Sounds.BLOCK_AMETHYST_BLOCK_CHIME, Sounds.BLOCK_STONE_HIT))
        .tint(Rgb.of(0x8A6F4E))
        .build();
  }

  /** A partner's upgrade overcharges by taking a bite of hunger, never the last two points. */
  public static final class Fuel extends FuelBlock<FuelBlock.Config> {
    public Fuel() {
      super(GeologyAddon.GEOLOGY);
      registerConfiguration(FuelBlock.Config.class);
      setIcon(Id.minecraft("bread"));
    }

    @Override
    public boolean canPay(FuelUse use) {
      return use.player().foodLevel() > 2;
    }

    @Override
    public boolean pay(FuelUse use) {
      return payHunger(use, 1);
    }
  }
}
