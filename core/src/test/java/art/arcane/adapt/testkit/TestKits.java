package art.arcane.adapt.testkit;

import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.platform.value.Id;

/** Mutation kits for test skills. */
public final class TestKits {
  private TestKits() {
  }

  /** A kit that accepts every partner, with a Fuel that always pays. */
  public static MutationKit open(Id skill) {
    return MutationKit.builder()
        .fuel(() -> new FreeFuel(skill))
        .sounds(SoundPalette.of(Id.minecraft("entity.player.attack.nodamage"), Id.minecraft("block.tuff.hit"),
            Id.minecraft("entity.chicken.egg"), Id.minecraft("block.wooden_button.click_on")))
        .build();
  }

  private static final class FreeFuel extends FuelBlock<FuelBlock.Config> {
    private FreeFuel(Id skill) {
      super(skill);
      registerConfiguration(FuelBlock.Config.class);
    }

    @Override
    public boolean canPay(FuelUse use) {
      return true;
    }

    @Override
    public boolean pay(FuelUse use) {
      return true;
    }
  }
}
